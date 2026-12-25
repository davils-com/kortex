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

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class FederationLimits(
    val endpoints: Int = MAX_ENDPOINTS,
    val slices: Int = MAX_SLICES,
    val patience: Duration = PATIENCE,
) {
    fun shareOf(peers: Int): FederationLimits = FederationLimits(
        endpoints = endpoints / peers.coerceAtLeast(1),
        slices = (slices / peers.coerceAtLeast(1)).coerceAtMost(MAX_SLICES_PER_PEER),
        patience = patience,
    )

    private companion object {
        private const val MAX_ENDPOINTS: Int = 100_000
        private const val MAX_SLICES: Int = 50_000
        private const val MAX_SLICES_PER_PEER: Int = 10_000
        private val PATIENCE: Duration = 10.seconds
    }
}
