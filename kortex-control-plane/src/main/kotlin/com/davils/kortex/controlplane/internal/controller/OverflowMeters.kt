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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kollect.core.MeterRegistry

internal fun MeterRegistry.observeOverflow(overflow: Overflow) {
    observedGauge(name = "kortex.controlplane.endpoints.omitted", configure = {
        description = "The instances of each service that do not fit into its endpoint slices, on the leader only."
        labelKeys("service")
    }) {
        overflow.counts.forEach { (service, count) -> observe(count.toDouble(), service) }
    }
}
