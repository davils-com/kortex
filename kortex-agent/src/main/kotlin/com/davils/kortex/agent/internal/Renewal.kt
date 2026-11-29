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

package com.davils.kortex.agent.internal

import com.davils.kore.core.failure.attempted
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

internal class Renewal<T : Any>(
    private val renewing: suspend () -> T?,
    private val expiry: () -> Instant,
    private val rotate: (T) -> Unit,
    private val clock: Clock,
    private val floor: Duration,
) {
    suspend fun run(): Nothing {
        while (true) {
            delay(pause())
            renew()
        }
    }

    suspend fun renew() {
        val renewed = attempted { renewing() }.getOrNull()
        renewed?.let(rotate)
    }

    fun pause(): Duration {
        val remaining = expiry() - clock.now()
        return maxOf(a = remaining / 2, b = floor)
    }
}
