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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane.internal.coordination

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.internal.registry.revokedUnless
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.CoordinationNames
import com.davils.kortex.core.coordination.Fence
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.ServerError
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.kv.KeyValue
import com.davils.kvant.core.txn.OperationResult
import com.davils.kvant.core.txn.TxnResult
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration

private const val ABSENT: Long = 0L

internal class Coordinator(
    private val client: EtcdClient,
    private val maxRecords: Int = CoordinationNames.MAX_RECORDS,
    private val maxClaims: Int = CoordinationNames.MAX_CLAIMS,
) {
    suspend fun acquire(scope: Scope, holder: String, ttl: Duration): Outcome<Tenure, CoordinationFailure> {
        if (!Coordinates.isValid(scope, holder = holder, ttl = ttl)) return Outcome.Failure(CoordinationFailure.Invalid)
        val key = scope.leaseKey
        val found = attempt {
            client.kv
                .get(key)
                .kvs
                .firstOrNull()
        }
        return found.coordinated { kept -> tenureOf(kept = kept, key = key, holder = holder, ttl = ttl) }
    }

    suspend fun release(scope: Scope, fence: Fence): Outcome<Unit, CoordinationFailure> {
        if (!Coordinates.isValid(scope)) return Outcome.Failure(CoordinationFailure.Invalid)
        val found = attempt {
            client.kv
                .get(scope.leaseKey)
                .kvs
                .firstOrNull()
        }
        return found.coordinated { kept -> releasedOf(kept, fence) }
    }

    suspend fun claim(
        scope: Scope,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> {
        val isValid = Coordinates.isValid(scope, key = key) && retention in Coordinates.retentions
        if (!isValid) return Outcome.Failure(CoordinationFailure.Invalid)
        val room = attempt { isRoomFor(key = scope.claimKey(key), all = scope.serviceClaims, most = maxClaims) }
        return room.coordinated { hasRoom ->
            Outcome.Failure(CoordinationFailure.Unavailable).takeUnless { hasRoom }
                ?: leased(scope = scope, fence = fence, key = key, retention = retention)
        }
    }

    private suspend fun leased(
        scope: Scope,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> {
        val granted = attempt { client.leases.grant(retention) }
        return granted.coordinated { lease -> claimed(scope = scope, fence = fence, key = key, lease = lease.id) }
    }

    suspend fun load(scope: Scope, key: String): Outcome<String?, CoordinationFailure> {
        if (!Coordinates.isValid(scope, key = key)) return Outcome.Failure(CoordinationFailure.Invalid)
        val found = attempt {
            client.kv
                .get(scope.recordKey(key))
                .kvs
                .firstOrNull()
        }
        return found.coordinated { kept -> Outcome.Success(kept?.run { value.decodeToString() }) }
    }

    suspend fun save(scope: Scope, fence: Fence, key: String, value: String): Outcome<Unit, CoordinationFailure> {
        val isValid = Coordinates.isValid(scope, key = key) && value.length <= Coordinates.MAX_VALUE_LENGTH
        if (!isValid) return Outcome.Failure(CoordinationFailure.Invalid)
        return attempt {
            isRoomFor(key = scope.recordKey(key), all = scope.serviceRecords, most = maxRecords)
        }.coordinated { hasRoom ->
            val written = attempt { savedOf(scope = scope, fence = fence, key = key, value = value, hasRoom = hasRoom) }
            written.coordinated(::savedOrRefused)
        }
    }

    suspend fun remove(scope: Scope, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> {
        if (!Coordinates.isValid(scope, key = key)) return Outcome.Failure(CoordinationFailure.Invalid)
        val removed = attempt {
            client.kv.txn {
                whenever { createRevision(scope.leaseKey) eq fence.token }
                then { delete(scope.recordKey(key)) }
            }
        }
        return removed.coordinated(::fenced)
    }

    private suspend fun isRoomFor(key: ByteString, all: ByteString, most: Int): Boolean {
        val counted = client.kv.get(all) {
            prefix()
            isCountOnly = true
        }
        return counted.count < most || client.kv.get(key) { isCountOnly = true }.count > 0L
    }

    private suspend fun savedOf(scope: Scope, fence: Fence, key: String, value: String, hasRoom: Boolean): TxnResult =
        client.kv.txn {
            whenever { createRevision(scope.leaseKey) eq fence.token }
            then {
                if (hasRoom) put(key = scope.recordKey(key), value = value.encodeToByteString())
            }
        }

    private fun savedOrRefused(done: TxnResult): Outcome<Unit, CoordinationFailure> {
        val isRefused = done.isSucceeded && done.results.isEmpty()
        if (isRefused) return Outcome.Failure(CoordinationFailure.Invalid)
        return fenced(done)
    }

    private suspend fun renewed(kept: KeyValue, holder: String): Outcome<Tenure, CoordinationFailure> {
        if (kept.value.decodeToString() != holder) return Outcome.Success(Tenure.Other)
        val renewed = attempt { client.leases.keepAliveOnce(kept.lease) }
        return renewed.coordinated { _ -> Outcome.Success(Tenure.Held(Fence(kept.createRevision))) }
    }

    private suspend fun taken(key: ByteString, holder: String, ttl: Duration): Outcome<Tenure, CoordinationFailure> {
        val granted = attempt { client.leases.grant(ttl) }
        return granted.coordinated { lease ->
            val written = client.revokedUnless(lease = lease.id, isKept = ::isTaken) {
                attempt {
                    client.kv.txn {
                        whenever { createRevision(key) eq ABSENT }
                        then { put(key = key, value = holder.encodeToByteString()) { this.lease = lease.id } }
                    }
                }
            }
            written.coordinated { done ->
                val tenure = Tenure.Held(Fence(done.header.revision)).takeIf { done.isSucceeded } ?: Tenure.Other
                Outcome.Success(tenure)
            }
        }
    }

    private suspend fun claimed(
        scope: Scope,
        fence: Fence,
        key: String,
        lease: Long,
    ): Outcome<Claim, CoordinationFailure> {
        val claimKey = scope.claimKey(key)
        val written = client.revokedUnless(lease = lease, isKept = ::isClaimed) {
            attempt {
                client.kv.txn {
                    whenever { createRevision(scope.leaseKey) eq fence.token }
                    then {
                        txn {
                            whenever { createRevision(claimKey) eq ABSENT }
                            then {
                                put(
                                    key = claimKey,
                                    value = fence.token.toString().encodeToByteString(),
                                ) { this.lease = lease }
                            }
                        }
                    }
                }
            }
        }
        return written.coordinated { done ->
            claimOf(done)?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(CoordinationFailure.Fenced)
        }
    }

    private fun isTaken(written: Outcome<TxnResult, EtcdFailure>): Boolean = written.getOrNull()?.isSucceeded == true

    private fun isClaimed(written: Outcome<TxnResult, EtcdFailure>): Boolean =
        written.getOrNull()?.let(::claimOf) == Claim.CLAIMED

    private suspend fun tenureOf(
        kept: KeyValue?,
        key: ByteString,
        holder: String,
        ttl: Duration,
    ): Outcome<Tenure, CoordinationFailure> {
        val present = kept ?: return taken(key, holder, ttl)
        return renewed(present, holder)
    }

    private suspend fun releasedOf(kept: KeyValue?, fence: Fence): Outcome<Unit, CoordinationFailure> {
        val present = kept ?: return Outcome.Success(Unit)
        return fencedRevoked(present, fence)
    }

    private suspend fun fencedRevoked(present: KeyValue, fence: Fence): Outcome<Unit, CoordinationFailure> {
        if (present.createRevision != fence.token) return Outcome.Failure(CoordinationFailure.Fenced)
        return revoked(present.lease)
    }

    private suspend fun revoked(lease: Long): Outcome<Unit, CoordinationFailure> {
        val revoked = attempt { client.leases.revoke(lease) }
        val failure = (revoked as? Outcome.Failure)?.failure
        val isGone = failure is EtcdFailure.Server && failure.error == ServerError.LEASE_NOT_FOUND
        if (isGone) return Outcome.Success(Unit)
        return revoked.coordinated { _ -> Outcome.Success(Unit) }
    }

    private fun fenced(done: TxnResult): Outcome<Unit, CoordinationFailure> {
        if (done.isSucceeded) return Outcome.Success(Unit)
        return Outcome.Failure(CoordinationFailure.Fenced)
    }

    private fun claimOf(done: TxnResult): Claim? {
        if (!done.isSucceeded) return null
        val nested = done.results.filterIsInstance<OperationResult.Nested>()
        val isClaimed = nested.any { inner -> inner.result.isSucceeded }
        return Claim.CLAIMED.takeIf { isClaimed } ?: Claim.TAKEN
    }
}
