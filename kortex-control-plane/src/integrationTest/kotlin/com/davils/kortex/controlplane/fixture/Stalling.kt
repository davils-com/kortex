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

package com.davils.kortex.controlplane.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import io.ktor.server.application.ApplicationCall
import io.ktor.server.routing.get

private const val SLICES_PATH: String = "/control-plane/endpointslices"

internal fun stalling(answer: suspend (ApplicationCall) -> Unit): Addon<UnconfiguredBuilder, Unconfigured, Unit> =
    createAddon(id = "com.acme.stalling") {
        requires(Server)
        extend(Routes, RouteContribution(setOf(Exposure.Mesh)) { get(SLICES_PATH) { answer(call) } })
        start { }
    }
