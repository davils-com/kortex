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

package com.davils.kortex.network.server

import io.ktor.server.routing.Route

/**
 * Routes an addon contributes under [Routes] for the listeners of [exposures], usually the routes kapi generated for
 * one of its OpenAPI documents, mounted with `mount`.
 *
 * [mount] runs once for every listener of a matching kind, after every addon of the service started.
 *
 * @property exposures the kinds of listener the routes are served on; never empty.
 * @property mount adds the routes.
 * @throws IllegalArgumentException when [exposures] is empty.
 * @since 1.0.0
 */
public class RouteContribution(public val exposures: Set<Exposure>, public val mount: Route.() -> Unit) {
    init {
        require(exposures.isNotEmpty()) { "Routes are exposed on at least one kind of listener" }
    }

    override fun toString(): String = "RouteContribution($exposures)"
}
