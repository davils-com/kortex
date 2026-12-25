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

import com.davils.knot.shutdown.ShutdownPhase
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
        val stopping = tasksOf(ShutdownPhase.Stop) + "kaddon.$name.stop"
        val registration = wiring.shutdown.register {
            stop {
                if (signals.isOwningEvents) {
                    task("kortex.$name.events-drain") {
                        timeout = DRAIN
                        stopping.forEach { task -> after(task) }
                        action { signals.events.drain(remaining - MARGIN) }
                    }
                }
                task("kortex.$name.failures-drain") {
                    timeout = DRAIN
                    stopping.forEach { task -> after(task) }
                    action { wiring.failures.drain() }
                }
            }
            release {
                if (signals.isOwningEvents) task("kortex.$name.events-close") { action { signals.events.close() } }
                task("kortex.$name.failures-close") { action { wiring.failures.close() } }
            }
        }
        val _ = registration.getOrThrow()
    }

    private fun tasksOf(phase: ShutdownPhase): List<String> {
        val configuration = wiring.shutdown.configuration
        val tasks = configuration.tasks.filter { task -> task.phase == phase }
        return tasks.map { task -> task.name.value }
    }

    private fun registerLogging(logging: LoggingSlot) {
        val configuration = wiring.shutdown.configuration
        val earlier = tasksOf(ShutdownPhase.Flush) + "kaddon.$name.finish"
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
        val DRAIN: Duration = 7.seconds
    }
}
