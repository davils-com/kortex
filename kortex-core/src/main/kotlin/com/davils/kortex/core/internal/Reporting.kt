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

import com.davils.knot.failure.FailureHandler
import com.davils.knot.failure.FailureHandlerBuilder
import com.davils.knot.failure.failures
import com.davils.knot.failure.render.CrashReportRenderer
import com.davils.knot.failure.render.RenderOptions
import com.davils.knot.shutdown.Shutdown
import com.davils.knot.shutdown.log.FailureLogging
import com.davils.kore.core.validation.violation.ViolationPath
import kotlinx.coroutines.CoroutineScope
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class Reporting(
    private val plan: Plan,
    private val signals: Signals,
    private val stopping: Shutdown,
    private val scope: CoroutineScope,
    private val refusals: Refusals,
    private val relay: SinkRelay,
) {
    val failures: FailureHandler = declared() ?: failures(scope) { shutdown = stopping }

    private fun declared(): FailureHandler? = refusals.contained(ViolationPath.named(Plan.FAILURE)) {
        failures(scope) { declare() }
    }

    private fun FailureHandlerBuilder.declare() {
        events = signals.events
        meters = signals.meters
        tracer = signals.tracer
        clock = signals.clock
        logging {
            logger = signals.logger
            failures = signals.failureDetail
        }
        plan.failure.invoke(this)
        sinks {
            sink(name = ADDONS, sink = relay) {
                val hasMessages = plan.failureDetail != FailureLogging.Type
                renderer = CrashReportRenderer.text(RenderOptions(hasMessages = hasMessages))
                timeout = SinkRelay.LIMIT + MARGIN
            }
        }
        refusals.reserve(
            block = Plan.FAILURE,
            kept = mapOf(
                "events" to (events === signals.events),
                "meters" to (meters === signals.meters),
                "tracer" to (tracer === signals.tracer),
                "clock" to (clock === signals.clock),
                "shutdown" to (shutdown == null),
            ),
        )
        shutdown = stopping
    }

    private companion object {
        const val ADDONS: String = "kortex-addons"
        val MARGIN: Duration = 1.seconds
    }
}
