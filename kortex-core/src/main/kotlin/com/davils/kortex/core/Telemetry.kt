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

package com.davils.kortex.core

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.trace.Tracer
import com.davils.konfetti.core.EventBus
import com.davils.kore.core.random.Entropy
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Clock
import kotlin.time.TimeSource

/**
 * What a service reports through and the time it runs on, as [TelemetryBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property events the event bus of the application, or null when the service creates its own.
 * @property meters the meters of the application, or null when the service creates its own.
 * @property tracer the tracer.
 * @property clock the clock.
 * @property timeSource the time source.
 * @property entropy the secure randomness.
 * @since 1.0.0
 */
public class Telemetry internal constructor(
    public val events: EventBus?,
    public val meters: MeterRegistry?,
    public val tracer: Tracer,
    public val clock: Clock,
    public val timeSource: TimeSource.WithComparableMarks,
    public val entropy: Entropy,
) : Validatable {
    override fun ValidationScope.validate(): Unit = Unit

    override fun toString(): String = "Telemetry(events=${events != null}, meters=${meters != null})"
}
