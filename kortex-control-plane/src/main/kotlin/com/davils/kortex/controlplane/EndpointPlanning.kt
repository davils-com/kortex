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
@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.internal.controller.DampeningPolicy
import com.davils.kortex.controlplane.internal.controller.Planning
import com.davils.kortex.controlplane.internal.controller.planOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import kotlin.time.Instant

/**
 * Plans the endpoint slices of [service] in [cell] as the endpoint controller plans one service it found changed,
 * so that the benchmarks of Kortex can measure that work: it picks the instances of the service among [instances]
 * and the slices of the service in the cell among [slices], keeps lost instances stale, packs the endpoints into
 * slices and returns the slices that would be written. Nothing is written.
 *
 * Shared between the modules of Kortex; not meant for consumers. Pure and thread-safe.
 *
 * @param cell the cell of the control plane.
 * @param region the region of the cell.
 * @param service the service to plan.
 * @param instances the instances of the cell.
 * @param slices the endpoint slices the control plane holds.
 * @param now the time of the pass.
 * @return the slices that would be written.
 * @since 1.0.0
 */
@DavilsInternal
public fun plannedSlicesOf(
    cell: String,
    region: String,
    service: String,
    instances: List<ControlPlaneInstance>,
    slices: List<ControlPlaneEndpointSlice>,
    now: Instant,
): List<ControlPlaneEndpointSlice> {
    val origin = ControlPlaneOrigin(cell = cell, region = region)
    val planning = Planning(origin = origin, policy = DampeningPolicy(), now = now, isPanicking = false)
    val members = instances.filter { instance -> instance.spec.service == service }
    val existing = slices.filter { slice -> slice.service == service && slice.origin.cell == cell }
    val planned = planning.planOf(service = service, members = members, existing = existing, split = null)
    return planned.written
}
