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

import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.federation.FederationController
import com.davils.kortex.controlplane.internal.federation.FederationLimits
import kotlin.time.Instant

private const val STARTED_AT: Long = 1_800_000_000L

internal class Federating(
    parts: Parts,
    val peers: FakePeers,
    limits: FederationLimits = FederationLimits(),
    val clock: Ticking = Ticking(Instant.fromEpochSeconds(STARTED_AT)),
) {
    val controller: FederationController = FederationController(
        parts = parts,
        peers = peers,
        clock = clock,
        timeSource = clock.timeSource,
        limits = limits,
    )
}
