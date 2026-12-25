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

package com.davils.kortex.controlplane.internal.rollout

import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import kotlin.time.Duration.Companion.days
import kotlin.time.DurationUnit

private val longest: Double = 1.days.toDouble(DurationUnit.SECONDS)

internal fun usableOf(signals: ControlPlaneSignals): ControlPlaneSignals {
    val bounds = signals.latencyBounds.orEmpty()
    val counts = signals.latencyCounts.orEmpty()
    val isAscending = bounds.zipWithNext().all { (lower, upper) -> lower < upper }
    val areBounds = bounds.all { bound -> bound in 0.0..longest } && isAscending
    val areCounts = counts.all { count -> count >= 0L } && counts.size == bounds.size + 1
    val isMeasured = areBounds && areCounts
    val requests = signals.requests.coerceAtLeast(0L)
    return signals.copy(
        requests = requests,
        errors = signals.errors.coerceIn(minimumValue = 0L, maximumValue = requests),
        latencyBounds = signals.latencyBounds.takeIf { isMeasured },
        latencyCounts = signals.latencyCounts.takeIf { isMeasured },
    )
}
