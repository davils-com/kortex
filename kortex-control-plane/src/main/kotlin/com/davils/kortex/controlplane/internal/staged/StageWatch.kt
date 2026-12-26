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

package com.davils.kortex.controlplane.internal.staged

import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatus
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class StageWatch(
    private val status: ControlPlaneStagingStatus?,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    private val began: ComparableTimeMark = timeSource.markNow()
    private val reached: MutableSet<String> = mutableSetOf()
    private var failingSince: ComparableTimeMark? = null

    val held: Duration get() = began.elapsedNow()

    val failing: Duration? get() = failingSince?.elapsedNow()

    fun isOf(config: ControlPlaneConfig): Boolean = config.status == status

    fun observe(config: ControlPlaneConfig, instances: Collection<ControlPlaneInstance>) {
        val ready = instances.filter(::isServing).map { instance -> instance.metadata.name }
        val leaving = instances.filter(::isLeaving).map { instance -> instance.metadata.name }
        reached += ready.filter { instance -> isCovered(config, instance) }
        reached -= leaving.toSet()
        val expected = reached + listOfNotNull(status?.canary)
        val isFailing = !ready.containsAll(expected)
        failingSince = (failingSince ?: timeSource.markNow()).takeIf { isFailing }
    }
}

internal fun isLeaving(instance: ControlPlaneInstance): Boolean = instance.status.terminating == true

internal fun isServing(instance: ControlPlaneInstance): Boolean = instance.status.ready && !isLeaving(instance)
