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

package com.davils.kortex.agent.internal

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.MeasureUnit
import kotlin.time.DurationUnit

private const val AGE: String = "kortex.agent.state.age"
private const val RESOURCE: String = "resource"

internal fun MeterRegistry.observeAges(informers: Map<String, Informer<*>>) {
    observedGauge(name = AGE, configure = {
        unit = MeasureUnit.SECONDS
        description = "The time since the control plane last confirmed what the agent knows of a kind of resource."
        labelKeys(RESOURCE)
    }) {
        informers.forEach { (resource, informer) ->
            informer.age?.let { age -> observe(age.toDouble(DurationUnit.SECONDS), resource) }
        }
    }
}
