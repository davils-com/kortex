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

import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.fleet.FleetController
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.rollout.RolloutJudge
import com.davils.kortex.controlplane.internal.staged.StagedController
import com.davils.kortex.network.client.ServiceClients
import kotlin.time.Clock

internal fun federationOf(parts: Parts, clients: ServiceClients?, clock: Clock): FederationController? {
    val check = parts.federation
    if (check == null || clients == null) return null
    val peers = MeshPeers(clients = clients, crypto = check.crypto)
    return FederationController(parts = parts, peers = peers, check = check, clock = clock)
}

internal fun leaderWork(
    judge: RolloutJudge,
    staged: StagedController,
    fleets: FleetController,
    federation: FederationController?,
): suspend (Fence) -> Unit = { fence ->
    judge.tick(fence)
    staged.tick(fence)
    fleets.tick(fence)
    federation?.tick(fence)
}
