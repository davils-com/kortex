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

import com.davils.kaddon.core.TelemetryBuilder
import com.davils.knot.shutdown.log.FailureLogging
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.EventBus
import com.davils.kore.kheck.Logger
import kotlin.time.Clock
import kotlin.time.TimeSource

internal class Signals(
    telemetry: TelemetryBuilder,
    val meters: MeterRegistry,
    val events: EventBus,
    val logger: Logger,
    val failureDetail: FailureLogging,
) {
    val tracer: Tracer = telemetry.tracer
    val clock: Clock = telemetry.clock
    val timeSource: TimeSource.WithComparableMarks = telemetry.timeSource
    val isOwningEvents: Boolean = telemetry.events == null
}
