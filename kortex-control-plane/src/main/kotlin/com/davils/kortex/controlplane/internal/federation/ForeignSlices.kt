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

package com.davils.kortex.controlplane.internal.federation

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice

internal suspend fun Parts.cachedSlices(): List<ControlPlaneEndpointSlice>? {
    val revision = endpointSlices.revision().getOrNull()
    val snapshot = revision?.let { seen -> sliceCache.reached(seen) }
    return snapshot?.run { items.values.toList() }
}

internal suspend fun Parts.foreignSlices(): List<ControlPlaneEndpointSlice>? {
    val known = cachedSlices() ?: endpointSlices.list().getOrNull()?.items
    return known?.filter { slice -> slice.origin.cell != locality.cell }
}

internal suspend fun Parts.removed(slice: ControlPlaneEndpointSlice, fence: Fence): Outcome<Unit, ControlPlaneFailure> {
    val metadata = slice.metadata
    return endpointSlices.delete(name = metadata.name, version = metadata.resourceVersion, fence = fence)
}
