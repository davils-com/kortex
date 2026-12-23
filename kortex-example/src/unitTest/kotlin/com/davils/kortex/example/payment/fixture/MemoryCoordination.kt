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

package com.davils.kortex.example.payment.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Duration

internal class MemoryCoordination : Coordination {
    private val leases: MutableMap<String, Mutex> = mutableMapOf()
    private val claims: MutableSet<String> = mutableSetOf()
    val records: MutableMap<String, String> = mutableMapOf()
    var isLoading: Boolean = true
    var isClaiming: Boolean = true
    var isSaving: Boolean = true

    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> = flow {
        emit(Leadership.Following)
        leases.getOrPut(lease, ::Mutex).withLock {
            emit(Leadership.Leading(Fence(1L)))
            awaitCancellation()
        }
    }

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> {
        if (!isClaiming) return Outcome.Failure(CoordinationFailure.Indeterminate)
        val claim = Claim.CLAIMED.takeIf { claims.add(placeOf(lease = lease, key = key)) } ?: Claim.TAKEN
        return Outcome.Success(claim)
    }

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> {
        if (!isLoading) return Outcome.Failure(CoordinationFailure.Unavailable)
        return Outcome.Success(records[placeOf(lease = lease, key = key)])
    }

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> {
        if (!isSaving) return Outcome.Failure(CoordinationFailure.Unavailable)
        records[placeOf(lease = lease, key = key)] = value
        return Outcome.Success(Unit)
    }

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> =
        Outcome.Failure(CoordinationFailure.Denied)

    fun placeOf(lease: String, key: String): String = "$lease/$key"
}
