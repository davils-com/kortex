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

package com.davils.kortex.addon.job.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.core.coordination.campaigned
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class MemoryCoordination(
    private val timeSource: TimeSource.WithComparableMarks,
    private val clock: Clock,
) : Coordination {
    private var fences: Long = 0L
    private var held: Pair<String, Fence>? = null
    val claims: MutableSet<String> = mutableSetOf()
    val records: MutableMap<String, String> = mutableMapOf()
    var acquisition: Acquisition? = null
    var claimFailure: CoordinationFailure? = null
    var loadFailure: CoordinationFailure? = null
    var saveFailure: CoordinationFailure? = null
    var isThrowing: Boolean = false

    fun expel() {
        held = null
    }

    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> = campaigned(
        ttl = ttl,
        timeSource = timeSource,
        clock = clock,
        acquire = { acquisition ?: acquired(holder) },
        release = { fence -> if (held?.second == fence) held = null },
    )

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> = guarded(fence, claimFailure) {
        Claim.CLAIMED.takeIf { claims.add(key) } ?: Claim.TAKEN
    }

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> {
        check(!isThrowing) { "The coordination fails" }
        return loadFailure?.let { failure -> Outcome.Failure(failure) } ?: Outcome.Success(records[key])
    }

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> = guarded(fence, saveFailure) { records[key] = value }

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> =
        guarded(fence, saveFailure) { val _ = records.remove(key) }

    private fun <T> guarded(
        fence: Fence,
        failure: CoordinationFailure?,
        block: () -> T,
    ): Outcome<T, CoordinationFailure> {
        val fenced = CoordinationFailure.Fenced.takeIf { held?.second != fence }
        val refusal = failure ?: fenced
        return refusal?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(block())
    }

    private fun acquired(holder: String): Acquisition {
        val current = held
        if (current != null) return Acquisition.Held(current.second).takeIf { current.first == holder } ?: REFUSED
        fences += 1L
        val fence = Fence(fences)
        held = holder to fence
        return Acquisition.Held(fence)
    }

    private companion object {
        private val REFUSED: Acquisition = Acquisition.Refused
    }
}
