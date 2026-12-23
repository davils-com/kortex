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

package com.davils.kortex.controlplane.internal.rollout.fixture

import com.davils.kortex.controlplane.internal.rollout.ALL
import com.davils.kortex.controlplane.internal.rollout.Totals
import com.davils.kortex.controlplane.internal.rollout.interval
import com.davils.kortex.controlplane.internal.rollout.isProgressing
import com.davils.kortex.controlplane.internal.rollout.nextOf
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.controlplane.internal.rollout.verdictOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysis

internal data class Traffic(val requests: Long, val stableRate: Double, val canaryRate: Double)

internal fun SplitMix.played(rollout: ControlPlaneRollout, traffic: Traffic, most: Int): Played {
    val analysis = rollout.analysis ?: ControlPlaneRolloutAnalysis()
    var current = rollout.copy(status = startOf(rollout))
    var intervals = 0
    while (isProgressing(current) && intervals < most) {
        val weight = (current.status ?: startOf(rollout)).weight.toLong()
        val canaryRequests = traffic.requests * weight / ALL
        val stableRequests = traffic.requests - canaryRequests
        val canary = Totals(requests = canaryRequests, errors = countOf(canaryRequests, traffic.canaryRate))
        val stable = Totals(requests = stableRequests, errors = countOf(stableRequests, traffic.stableRate))
        val verdict = verdictOf(canary = canary, stable = stable, analysis = analysis)
        current = current.copy(status = nextOf(current, verdict, analysis.interval))
        intervals += 1
    }
    return Played(phase = (current.status ?: startOf(rollout)).phase, intervals = intervals)
}
