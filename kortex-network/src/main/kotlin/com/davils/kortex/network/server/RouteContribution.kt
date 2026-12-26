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

package com.davils.kortex.network.server

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import io.ktor.server.routing.Route
import com.davils.kapi.runtime.server.operation.Routes as GeneratedRoutes

/**
 * Routes an addon contributes under [Routes] for the listeners of [exposures], usually the routes kapi generated for
 * one of its OpenAPI documents, handed over as [generated].
 *
 * The mesh listener knows every operation and every WebSocket channel of [generated] by its name, so an access policy
 * that names operations opens exactly those to its sources. The routes [mount] adds are known only by the one name
 * [operation], which such a policy names as well; without it, only a caller that may call the whole service reaches
 * them and every other one is refused with 403. That holds for generated routes mounted by [mount], too.
 *
 * ```kotlin
 * extend(Routes, RouteContribution(setOf(Exposure.Mesh), listOf(PaymentsRoutes(service))))
 * extend(Routes, RouteContribution(setOf(Exposure.Mesh), operation = "refund") { post("/refunds") { refund(call) } })
 * ```
 *
 * An operation of [generated] with security runs as the caller its credential proves, see [CallAuthorizers], every
 * other route as the peer of the call, see [currentPeer]. Hand operations with security over as [generated]: mounted by
 * [mount] on the mesh or the IPC listener they fail with 500, because the peer already is the principal of the call.
 *
 * [mount] runs once for every listener of a matching kind, after every addon of the service started and before the
 * routes of [generated] are added, so that it can install what those need, such as the `WebSockets` of Ktor for a
 * channel, whose two queues of frames need a bound, or the service does not start.
 *
 * @property exposures the kinds of listener the routes are served on; never empty.
 * @param generated the routes kapi generated; none by default.
 * @property operation the name under which an access policy opens the routes of [mount], or `null` when none does.
 * @property mount adds routes of its own; none by default.
 * @throws IllegalArgumentException when [exposures] is empty or [operation] is blank.
 * @since 1.0.0
 */
public class RouteContribution(
    public val exposures: Set<Exposure>,
    generated: List<GeneratedRoutes> = emptyList(),
    public val operation: String? = null,
    public val mount: Route.() -> Unit = {},
) {
    /**
     * The routes kapi generated, whose operations and channels access policies name.
     *
     * @since 1.0.0
     */
    public val generated: List<GeneratedRoutes> = generated.immutableList()

    init {
        require(exposures.isNotEmpty()) { "Routes are exposed on at least one kind of listener" }
        require(operation == null || operation.isNotBlank()) { "The name of an operation is not blank" }
    }

    override fun toString(): String = "RouteContribution($exposures)"
}
