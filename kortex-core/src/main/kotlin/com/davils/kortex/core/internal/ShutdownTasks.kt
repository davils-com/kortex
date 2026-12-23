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

package com.davils.kortex.core.internal

import com.davils.knot.failure.failures
import com.davils.knot.shutdown.ShutdownPhase
import com.davils.knot.shutdown.eventBus
import com.davils.kore.core.validation.violation.ViolationPath
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class ShutdownTasks(private val name: String, private val wiring: Wiring, private val refusals: Refusals) {
    fun register(logging: LoggingSlot) {
        val _ = refusals.contained(ViolationPath.named(Plan.SHUTDOWN)) {
            registerSignals()
            registerLogging(logging)
        }
    }

    private fun registerSignals() {
        val signals = wiring.signals
        val registration = wiring.shutdown.register {
            if (signals.isOwningEvents) eventBus(bus = signals.events, name = "kortex.$name.events")
            failures(handler = wiring.failures, name = "kortex.$name.failures")
        }
        val _ = registration.getOrThrow()
    }

    private fun registerLogging(logging: LoggingSlot) {
        val configuration = wiring.shutdown.configuration
        val flushing = configuration.tasks.filter { task -> task.phase == ShutdownPhase.Flush }
        val earlier = flushing.map { task -> task.name.value } + "kaddon.$name.finish"
        val registration = wiring.shutdown.register {
            flush {
                task("kortex.$name.logging") {
                    timeout = configuration.gracePeriod
                    earlier.forEach { task -> after(task) }
                    action { logging.close(budget = remaining - MARGIN) }
                }
            }
        }
        val _ = registration.getOrThrow()
    }

    private companion object {
        val MARGIN: Duration = 1.seconds
    }
}
