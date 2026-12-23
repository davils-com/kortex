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

package com.davils.kortex.network.client.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kortex.core.deadline.currentDeadline
import com.davils.kortex.core.trace.currentTrace
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get

internal const val ECHO_PATH: String = "/echo"
internal const val NO_TRACE: String = "untraced"
internal const val NO_DEADLINE: String = "unbounded"
internal const val BOUNDED: String = "bounded"

internal fun echo(service: String): Addon<UnconfiguredBuilder, Unconfigured, String> =
    createAddon(id = "com.acme.echo") {
        extend(Routes, RouteContribution(setOf(Exposure.Mesh)) { answer(service, Exposure.Mesh) })
        extend(Routes, RouteContribution(setOf(Exposure.Ipc)) { answer(service, Exposure.Ipc) })
        start { service }
    }

private fun Route.answer(service: String, exposure: Exposure) {
    get(ECHO_PATH) {
        val trace = currentTrace()?.traceId ?: NO_TRACE
        val deadline = BOUNDED.takeIf { currentDeadline() != null } ?: NO_DEADLINE
        call.respondText(listOf(service, exposure.name, trace, deadline).joinToString(SEPARATOR))
    }
}

internal const val SEPARATOR: String = "|"
