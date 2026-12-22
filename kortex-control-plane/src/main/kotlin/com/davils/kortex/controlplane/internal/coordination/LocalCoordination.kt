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
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.core.coordination.campaigned
import kotlinx.coroutines.flow.Flow
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class LocalCoordination(
    private val coordinator: Coordinator,
    private val service: String,
    private val timeSource: TimeSource.WithComparableMarks,
) : Coordination {
    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> {
        val scope = Scope(service, lease)
        require(
            Coordinates.isValid(scope, holder = holder, ttl = ttl),
        ) { "The lease, the holder or the ttl is invalid" }
        return campaigned(
            ttl = ttl,
            timeSource = timeSource,
            acquire = { acquisitionOf(coordinator.acquire(scope, holder, ttl)) },
            release = { fence -> coordinator.release(scope, fence) },
        )
    }

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> = coordinator.claim(
        scope = Scope(service, lease),
        fence = fence,
        key = key,
        retention = retention,
    )

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> =
        coordinator.load(Scope(service, lease), key)

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> = coordinator.save(
        scope = Scope(service, lease),
        fence = fence,
        key = key,
        value = value,
    )

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> =
        coordinator.remove(Scope(service, lease), fence, key)

    override fun toString(): String = "LocalCoordination($service)"
}

internal fun acquisitionOf(outcome: Outcome<Tenure, CoordinationFailure>): Acquisition = when (outcome) {
    is Outcome.Success -> {
        when (val tenure = outcome.value) {
            is Tenure.Held -> Acquisition.Held(tenure.fence)
            Tenure.Other -> Acquisition.Refused
        }
    }

    is Outcome.Failure -> {
        Acquisition.Failed
    }
}
