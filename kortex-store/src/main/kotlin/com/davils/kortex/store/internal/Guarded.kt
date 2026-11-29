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

package com.davils.kortex.store.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.store.Grant
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.Lease
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.OperationResult
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.StoreStatus
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.WatchEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.time.Duration

internal class Guarded(
    private val store: Backend,
    private val grants: List<Grant>,
    private val principal: String,
) : StoreClient {
    private val reads: List<Bounds> = grants.flatMap { grant -> grant.reads.map(KeyRange::bounds) }
    private val writes: List<Bounds> = grants.flatMap { grant -> grant.writes.map(KeyRange::bounds) }
    private val isCompactAllowed: Boolean = grants.any { grant -> grant.isCompactAllowed }

    override suspend fun range(operation: Operation.Range): Outcome<OperationResult.Range, StoreFailure> =
        permitted(isReadable(operation.range)) { store.range(operation) }

    override suspend fun put(operation: Operation.Put): Outcome<OperationResult.Put, StoreFailure> =
        permitted(isAllowed(operation)) { store.put(operation) }

    override suspend fun delete(operation: Operation.Delete): Outcome<OperationResult.Delete, StoreFailure> =
        permitted(isWritable(operation.range)) { store.delete(operation) }

    override suspend fun txn(txn: Txn): Outcome<TxnResult, StoreFailure> {
        val areComparesReadable = txn.compares.all { compare -> isReadable(KeyRange.Single(compare.key)) }
        val operations = txn.success + txn.failure
        val areOperationsAllowed = operations.all { operation -> isAllowed(operation) }
        return permitted(areComparesReadable && areOperationsAllowed) { store.txn(txn) }
    }

    override suspend fun compact(revision: Revision): Outcome<Revision, StoreFailure> =
        permitted(isCompactAllowed) { store.compact(revision) }

    override fun watch(range: KeyRange, startRevision: Revision?, isPreviousReturned: Boolean): Flow<WatchEvent> {
        val refused = flowOf(WatchEvent.Cancelled(StoreFailure.PermissionDenied))
        return store.watch(range, startRevision, isPreviousReturned).takeIf { isReadable(range) } ?: refused
    }

    override suspend fun grant(ttl: Duration): Outcome<Lease, StoreFailure> =
        permitted(writes.isNotEmpty()) { store.grantOwned(ttl = ttl, owner = principal) }

    override suspend fun keepAlive(lease: LeaseId): Outcome<Lease, StoreFailure> =
        owned(lease) { store.keepAlive(lease) }

    override suspend fun revoke(lease: LeaseId): Outcome<Revision, StoreFailure> = owned(lease) { store.revoke(lease) }

    override suspend fun lease(lease: LeaseId): Outcome<Lease, StoreFailure> = owned(lease) { store.lease(lease) }

    override suspend fun status(): Outcome<StoreStatus, StoreFailure> = permitted(
        grants.isNotEmpty(),
    ) { store.status() }

    override fun toString(): String = "Guarded(${grants.size} grants)"

    private suspend fun isAllowed(operation: Operation): Boolean = when (operation) {
        is Operation.Range -> isReadable(operation.range)
        is Operation.Put -> isWritable(KeyRange.Single(operation.key)) && isOwned(operation.lease)
        is Operation.Delete -> isWritable(operation.range)
    }

    private suspend fun isOwned(lease: LeaseId?): Boolean = lease == null || store.ownerOf(lease) == principal

    private fun isReadable(range: KeyRange): Boolean = isCovered(range, reads)

    private fun isWritable(range: KeyRange): Boolean = isCovered(range, writes)

    private fun isCovered(range: KeyRange, permitted: List<Bounds>): Boolean {
        val asked = range.bounds()
        return permitted.any { bounds -> bounds.covers(asked) }
    }

    private suspend fun <T> owned(
        lease: LeaseId,
        call: suspend () -> Outcome<T, StoreFailure>,
    ): Outcome<T, StoreFailure> {
        val isOwner = store.ownerOf(lease) == principal
        return Outcome.Failure(StoreFailure.LeaseNotFound(lease)).takeUnless { isOwner } ?: call()
    }

    private suspend fun <T> permitted(
        isPermitted: Boolean,
        call: suspend () -> Outcome<T, StoreFailure>,
    ): Outcome<T, StoreFailure> = Outcome.Failure(StoreFailure.PermissionDenied).takeUnless { isPermitted } ?: call()
}
