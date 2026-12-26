/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.fixture.etcd

import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.kv.DeleteBuilder
import com.davils.kvant.core.kv.DeleteResult
import com.davils.kvant.core.kv.GetBuilder
import com.davils.kvant.core.kv.GetResult
import com.davils.kvant.core.kv.KeyValue
import com.davils.kvant.core.kv.KeyValueStore
import com.davils.kvant.core.kv.ListBuilder
import com.davils.kvant.core.kv.PutBuilder
import com.davils.kvant.core.kv.PutResult
import com.davils.kvant.core.kv.ResponseHeader
import com.davils.kvant.core.lease.LeaseGrant
import com.davils.kvant.core.lease.Leases
import com.davils.kvant.core.txn.TxnBuilder
import com.davils.kvant.core.txn.TxnResult
import com.davils.kvant.core.watch.WatchBuilder
import com.davils.kvant.core.watch.WatchResponse
import com.davils.kvant.core.watch.Watcher
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.minusAssign
import kotlin.concurrent.atomics.plusAssign
import kotlin.time.Duration

public const val CONFLICT: String = "conflict"

private const val IMPOSSIBLE: Long = 1L

private val NEVER: ByteString = "/never".encodeToByteString()

public class BrokenEtcd(private val inner: EtcdClient) : EtcdClient by inner {
    @Volatile
    public var isBroken: Boolean = false

    @Volatile
    public var failing: Set<String> = emptySet()

    @Volatile
    public var hanging: Set<String> = emptySet()

    @Volatile
    public var rangesBeforeFailure: Int = Int.MAX_VALUE

    @Volatile
    public var rangesToFail: Int = 0

    @Volatile
    public var isWatchCrashing: Boolean = false

    private val counted: ConcurrentHashMap<String, AtomicInt> = ConcurrentHashMap()

    public val calls: Map<String, Int> get() = counted.mapValues { (_, count) -> count.load() }

    override val kv: KeyValueStore = BrokenKv(inner.kv)

    override val leases: Leases = BrokenLeases(inner.leases)

    override val watcher: Watcher = BrokenWatcher(inner.watcher)

    public fun forgetCalls() {
        counted.clear()
    }

    private suspend fun check(operation: String) {
        val count = counted.computeIfAbsent(operation) { _ -> AtomicInt(0) }
        count += 1
        if (isBroken || operation in failing) throw EtcdException(EtcdFailure.Unreachable)
        if (operation in hanging) awaitCancellation()
    }

    private suspend fun checkRange() {
        rangesBeforeFailure -= 1
        rangesToFail -= 1
        if (rangesBeforeFailure < 0 || rangesToFail >= 0) throw EtcdException(EtcdFailure.Unreachable)
        check("range")
    }

    private inner class BrokenKv(private val kv: KeyValueStore) : KeyValueStore {
        override suspend fun get(key: ByteString, configure: GetBuilder.() -> Unit): GetResult {
            checkRange()
            return kv.get(key, configure)
        }

        override fun list(prefix: ByteString, configure: ListBuilder.() -> Unit): Flow<KeyValue> = flow {
            checkRange()
            kv.list(prefix, configure).collect { value -> emit(value) }
        }

        override suspend fun put(key: ByteString, value: ByteString, configure: PutBuilder.() -> Unit): PutResult {
            check("put")
            return kv.put(key, value, configure)
        }

        override suspend fun delete(key: ByteString, configure: DeleteBuilder.() -> Unit): DeleteResult {
            check("delete")
            return kv.delete(key, configure)
        }

        override suspend fun txn(configure: TxnBuilder.() -> Unit): TxnResult {
            check("txn")
            val isConflicting = CONFLICT in failing
            return kv.txn {
                configure()
                if (isConflicting) whenever { createRevision(NEVER) eq IMPOSSIBLE }
            }
        }

        override suspend fun compact(revision: Long, isPhysical: Boolean): ResponseHeader {
            check("compact")
            return kv.compact(revision, isPhysical)
        }
    }

    private inner class BrokenLeases(private val leases: Leases) : Leases by leases {
        override suspend fun grant(ttl: Duration, id: Long): LeaseGrant {
            check("grant")
            return leases.grant(ttl, id)
        }

        override suspend fun revoke(id: Long) {
            check("revoke")
            leases.revoke(id)
        }

        override suspend fun keepAliveOnce(id: Long): Duration {
            check("keepAlive")
            return leases.keepAliveOnce(id)
        }
    }

    private inner class BrokenWatcher(private val watcher: Watcher) : Watcher by watcher {
        override fun watch(key: ByteString, configure: WatchBuilder.() -> Unit): Flow<WatchResponse> = flow {
            check("watch")
            if (isWatchCrashing) error("The watch crashed")
            watcher.watch(key, configure).collect { response -> emit(response) }
        }
    }
}
