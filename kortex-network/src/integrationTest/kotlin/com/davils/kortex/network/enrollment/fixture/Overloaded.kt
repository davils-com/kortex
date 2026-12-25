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

package com.davils.kortex.network.enrollment.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondText
import io.ktor.server.routing.post

private const val PROBLEM: String =
    """{"type":"about:blank","title":"The server is overloaded","status":503,"code":"kapi.server.unavailable"}"""

internal fun overloaded(): Addon<UnconfiguredBuilder, Unconfigured, Unit> = createAddon(id = "com.acme.overloaded") {
    requires(Server)
    val refusing = RouteContribution(setOf(Exposure.Bootstrap)) {
        post("/authority/enrollments") {
            call.respondText(
                text = PROBLEM,
                contentType = ContentType.Application.ProblemJson,
                status = HttpStatusCode.ServiceUnavailable,
            )
        }
    }
    extend(Routes, refusing)
    start { }
}
