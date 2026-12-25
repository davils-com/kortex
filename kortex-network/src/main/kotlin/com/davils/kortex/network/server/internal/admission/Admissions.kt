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

package com.davils.kortex.network.server.internal.admission

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kontinuity.adaptive.LimitAlgorithm
import com.davils.kontinuity.adaptive.aimdLimit
import com.davils.kontinuity.adaptive.concurrencyLimiter
import com.davils.kontinuity.adaptive.fixedLimit
import com.davils.kontinuity.adaptive.gradient2Limit
import com.davils.kontinuity.adaptive.vegasLimit
import com.davils.kontinuity.core.environment
import com.davils.kortex.network.server.Admission
import com.davils.kortex.network.server.AdmissionAlgorithm
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.OperationGuard

internal fun algorithmOf(settings: Admission): LimitAlgorithm {
    val initial = settings.initialLimit
    val min = settings.minLimit
    val max = settings.maxLimit
    return when (settings.algorithm) {
        AdmissionAlgorithm.Gradient2 -> gradient2Limit(initial = initial, min = min, max = max)
        AdmissionAlgorithm.Aimd -> aimdLimit(initial = initial, min = min, max = max)
        AdmissionAlgorithm.Vegas -> vegasLimit(initial = initial, min = min, max = max)
        AdmissionAlgorithm.Fixed -> fixedLimit(initial)
    }
}

internal fun admissionOf(
    context: AddonContext,
    exposure: Exposure,
    settings: Admission,
    guards: List<OperationGuard> = emptyList(),
): ListenerAdmission {
    val environment = environment {
        timeSource = context.timeSource
        entropy(context.entropy)
        events(context.events)
        meters(context.meters)
        scope(context.scope)
    }
    val name = "server-${exposure.name.lowercase()}"
    val limiter = concurrencyLimiter(name = name, environment = environment) { algorithm = algorithmOf(settings) }
    val signals = AdmissionSignals(
        exposure = exposure,
        events = context.events,
        meters = context.meters,
        timeSource = context.timeSource,
    )
    return ListenerAdmission(
        exposure = exposure,
        settings = settings,
        limiter = limiter,
        signals = signals,
        entropy = context.entropy,
        estimates = Estimates(context.timeSource),
        guards = guards,
    )
}
