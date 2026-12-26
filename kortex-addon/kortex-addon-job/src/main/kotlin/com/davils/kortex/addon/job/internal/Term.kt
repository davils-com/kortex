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

package com.davils.kortex.addon.job.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.job.JobsModel
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence

internal class Term(private val coordination: Coordination, private val settings: JobsModel, val fence: Fence) {
    private val lease: String = settings.lease

    suspend fun claim(key: String): Outcome<Claim, CoordinationFailure> = asked {
        coordination.claim(lease = lease, fence = fence, key = key, retention = settings.claimRetention)
    }

    suspend fun load(key: String): Outcome<String?, CoordinationFailure> = asked { coordination.load(lease, key) }

    suspend fun save(key: String, value: String): Outcome<Unit, CoordinationFailure> = asked {
        coordination.save(lease = lease, fence = fence, key = key, value = value)
    }

    suspend fun remove(key: String): Outcome<Unit, CoordinationFailure> = asked {
        coordination.remove(lease = lease, fence = fence, key = key)
    }

    private suspend fun <T> asked(
        block: suspend () -> Outcome<T, CoordinationFailure>,
    ): Outcome<T, CoordinationFailure> =
        attempted { block() }.getOrDefault(Outcome.Failure(CoordinationFailure.Indeterminate))
}
