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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.kv.KeyValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transform
import kotlinx.io.bytestring.ByteString

internal class Resources<T>(
    private val client: EtcdClient,
    private val kind: Kind<T>,
    private val maxListed: Int = RegistryLimits.MAX_LISTED,
) {
    suspend fun list(): Outcome<Listed<T>, ControlPlaneFailure> = attempt { listed(revisionNow()) }.then(::bounded)

    suspend fun listAt(revision: Long): Outcome<Listed<T>, ControlPlaneFailure> {
        val read = attempt { listed(revision) }
        val isGone = read.failureOrNull()?.let(::isGone) == true
        return Outcome.Failure(ControlPlaneFailure.Expired).takeIf { isGone } ?: read.then(::bounded)
    }

    fun all(): Flow<T> {
        val values = client.kv.list(kind.prefix) { pageSize = RegistryLimits.PAGE_SIZE }
        return values.mapNotNull(::resourceOf)
    }

    suspend fun revision(): Outcome<Long, ControlPlaneFailure> =
        attempt { revisionNow() }.then { revision -> Outcome.Success(revision) }

    suspend fun get(name: String): Outcome<Stored<T>, ControlPlaneFailure> = attempt {
        client.kv
            .get(kind.keyOf(name))
            .kvs
            .firstOrNull()
    }.then { found ->
        val stored = found?.let(::storedOf)
        val failure = ControlPlaneFailure.Unreadable.takeIf { found != null } ?: ControlPlaneFailure.Missing
        stored?.let { kept -> Outcome.Success(kept) } ?: Outcome.Failure(failure)
    }

    suspend fun put(
        resource: T,
        lease: Long = NO_LEASE,
        fence: Fence? = null,
        guard: Guard? = null,
    ): Outcome<T, ControlPlaneFailure> {
        val written = isolated { kind.encoded(resource) }
        val encoded = written.getOrNull()?.takeIf { value -> kind.isFitting(resource, value) }
        return encoded?.let { value ->
            stored(resource = resource, encoded = value, lease = lease, fence = fence, guard = guard)
        } ?: Outcome.Failure(ControlPlaneFailure.Invalid)
    }

    private suspend fun stored(
        resource: T,
        encoded: ByteString,
        lease: Long,
        fence: Fence?,
        guard: Guard?,
    ): Outcome<T, ControlPlaneFailure> {
        val key = kind.keyOf(kind.nameOf(resource))
        val version = kind.versionOf(resource)
        val written = attempt {
            client.kv.txn {
                whenever {
                    if (version == null) createRevision(key) eq ABSENT
                    version?.let { known -> modRevision(key) eq known }
                    fence?.run { holds() }
                    guard?.run { isUnmoved() }
                }
                then {
                    put(key, encoded) { this.lease = lease }
                    guard?.let { held -> put(key = held.key, value = held.key) }
                }
            }
        }
        return written.then { done ->
            val stored = kind.versioned(resource, done.header.revision)
            Outcome.Success(stored).takeIf { done.isSucceeded } ?: Outcome.Failure(ControlPlaneFailure.Conflict)
        }
    }

    suspend fun delete(name: String, version: Long?, fence: Fence? = null): Outcome<Unit, ControlPlaneFailure> {
        val key = kind.keyOf(name)
        val found = attempt {
            client.kv
                .get(key)
                .kvs
                .firstOrNull()
        }
        return found.then { kept ->
            kept?.let { present -> removed(present, version ?: present.modRevision, fence) }
                ?: Outcome.Failure(ControlPlaneFailure.Missing)
        }
    }

    fun watch(after: Long?): Flow<Change<T>> {
        val responses = client.watcher.watch(kind.prefix) {
            prefix()
            after?.let { revision -> startRevision = revision + 1 }
        }
        val changes = responses.transform<_, Change<T>> { response ->
            response.events.map(kind::changeOf).forEach { change -> emit(change) }
        }
        return changes.catch { cause ->
            if (cause !is EtcdException) throw cause
            emit(Change.Cancelled(revision = CANCELLED))
        }
    }

    private suspend fun revisionNow(): Long {
        val counted = client.kv.get(kind.prefix) {
            prefix()
            isCountOnly = true
        }
        return counted.header.revision
    }

    private fun bounded(found: Listed<T>): Outcome<Listed<T>, ControlPlaneFailure> {
        val isBounded = found.items.size <= maxListed
        return Outcome.Success(found).takeIf { isBounded } ?: Outcome.Failure(ControlPlaneFailure.Unavailable)
    }

    private suspend fun listed(revision: Long): Listed<T> {
        val values = client.kv.list(kind.prefix) {
            this.revision = revision
            pageSize = kind.pageSize
        }
        val bounded = values.take(maxListed + 1).toList()
        return Listed(items = bounded.mapNotNull(::resourceOf), revision = revision)
    }

    private suspend fun removed(found: KeyValue, expected: Long, fence: Fence?): Outcome<Unit, ControlPlaneFailure> {
        val removal = attempt {
            client.kv.txn {
                whenever {
                    modRevision(found.key) eq expected
                    fence?.run { holds() }
                }
                then { delete(found.key) }
            }
        }
        return removal.then { done ->
            Outcome.Success(Unit).takeIf { done.isSucceeded } ?: Outcome.Failure(ControlPlaneFailure.Conflict)
        }
    }

    private fun storedOf(found: KeyValue): Stored<T>? = resourceOf(found)?.let { resource ->
        Stored(resource = resource, lease = found.lease.takeIf { lease -> lease != NO_LEASE })
    }

    private fun resourceOf(found: KeyValue): T? = kind.decode(found)

    private companion object {
        private const val ABSENT: Long = 0L
        private const val CANCELLED: Long = 0L
        private const val NO_LEASE: Long = 0L
    }
}
