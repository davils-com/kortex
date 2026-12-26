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
import kotlin.time.ComparableTimeMark

internal class Window(
    val since: Long,
    val startedAt: ComparableTimeMark,
    val stepStartedAt: ComparableTimeMark,
    val baseline: Map<String, ControlPlaneSignals> = emptyMap(),
) {
    fun seen(sampled: Map<String, Sample>): Window {
        val fresh = sampled.filter { (name, sample) -> name !in baseline && sample.revision > since }
        return Window(
            since = since,
            startedAt = startedAt,
            stepStartedAt = stepStartedAt,
            baseline = baseline + fresh.mapValues { (_, sample) -> sample.signals },
        )
    }

    fun next(now: ComparableTimeMark, isMoved: Boolean): Window =
        Window(since = since, startedAt = now, stepStartedAt = stepStartedAt.takeUnless { isMoved } ?: now)
}
