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

package com.davils.kortex.addon.postgres.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal class Tenure(private val coordination: Coordination, private val fence: Fence) {
    suspend fun claim(key: String, retention: Duration = 1.minutes): Any? = shown(
        coordination.claim(lease = LEASE, fence = fence, key = key, retention = retention),
    )

    suspend fun save(key: String, value: String): Any? =
        shown(coordination.save(lease = LEASE, fence = fence, key = key, value = value))

    suspend fun remove(key: String): Any? = shown(coordination.remove(lease = LEASE, fence = fence, key = key))

    suspend fun load(key: String): Any? = shown(coordination.load(lease = LEASE, key = key))

    private fun <T> shown(outcome: Outcome<T, CoordinationFailure>): Any? =
        outcome.failureOrNull() ?: outcome.getOrNull()

    companion object {
        const val LEASE: String = "nightly"
    }
}
