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

package com.davils.kortex.controlplane.internal.federation.fixture

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.TrustBundleRefusal
import com.davils.kortex.controlplane.internal.federation.Peers
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlanePeering
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import kotlinx.coroutines.awaitCancellation

internal class FakePeers(
    var bundle: ControlPlaneTrustBundle? = null,
    var slices: List<ControlPlaneEndpointSlice>? = null,
    var isBroken: Boolean = false,
    var silent: Set<String> = emptySet(),
    var refusal: TrustBundleRefusal = TrustBundleRefusal.Unreachable,
) : Peers {
    override suspend fun bundleOf(peering: ControlPlanePeering): Outcome<ControlPlaneTrustBundle, TrustBundleRefusal> {
        check(!isBroken) { "The peer broke" }
        if (peering.cell in silent) awaitCancellation()
        val offered = bundle?.takeIf { found -> found.cell == peering.cell }
        return offered?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(refusal)
    }

    override suspend fun slicesOf(peering: ControlPlanePeering): List<ControlPlaneEndpointSlice>? {
        if (peering.cell in silent) awaitCancellation()
        return slices?.filter { slice -> slice.origin.cell == peering.cell || peering.cell == PEER_CELL }
    }
}
