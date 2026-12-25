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
import com.davils.kortex.core.Rejection
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.get
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign

internal const val ASKED_SECONDS: Int = 30

@OptIn(ExperimentalAtomicApi::class)
internal fun refusing(rejection: Rejection, refused: AtomicInt): Addon<UnconfiguredBuilder, Unconfigured, Rejection> =
    createAddon(id = "com.acme.refusing") {
        val contribution = RouteContribution(setOf(Exposure.Mesh)) {
            get(ECHO_PATH) {
                refused += 1
                call.response.header(name = Rejection.HEADER, value = rejection.token)
                call.response.header(name = HttpHeaders.RetryAfter, value = ASKED_SECONDS.toString())
                call.respond(HttpStatusCode.ServiceUnavailable)
            }
        }
        extend(Routes, contribution)
        start { rejection }
    }
