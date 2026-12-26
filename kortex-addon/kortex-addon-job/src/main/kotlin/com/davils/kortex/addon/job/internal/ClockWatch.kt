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

package com.davils.kortex.addon.job.internal

import com.davils.kaddon.core.addon.AddonContext
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class ClockWatch(private val context: AddonContext, private val report: suspend (Duration) -> Unit) {
    suspend fun watch() {
        while (true) {
            val begun = context.timeSource.markNow()
            val begunAt = context.clock.now()
            delay(INTERVAL)
            val moved = context.clock.now() - begunAt
            val drift = moved - begun.elapsedNow()
            if (drift.absoluteValue > TOLERANCE) report(drift)
        }
    }

    private companion object {
        private val INTERVAL: Duration = 5.seconds
        private val TOLERANCE: Duration = 2.seconds
    }
}
