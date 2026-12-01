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

package com.davils.kortex.plugin.kron.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration

internal class FakeCoordination : Coordination {
    val leadership: MutableStateFlow<Leadership> = MutableStateFlow(Leadership.Following)
    val claims: ConcurrentLinkedQueue<Outcome<Claim, CoordinationFailure>> = ConcurrentLinkedQueue()
    val records: ConcurrentHashMap<String, String> = ConcurrentHashMap()
    val claimed: ConcurrentLinkedQueue<String> = ConcurrentLinkedQueue()

    @Volatile
    var isLoadFailing: Boolean = false

    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> = leadership

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> {
        claimed += key
        return claims.poll() ?: Outcome.Success(Claim.CLAIMED)
    }

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> {
        if (isLoadFailing) return Outcome.Failure(CoordinationFailure.Unavailable)
        return Outcome.Success(records[key])
    }

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> {
        records[key] = value
        return Outcome.Success(Unit)
    }

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> {
        records.remove(key)
        return Outcome.Success(Unit)
    }
}
