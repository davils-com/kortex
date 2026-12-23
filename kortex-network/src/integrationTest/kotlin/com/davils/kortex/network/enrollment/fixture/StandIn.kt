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
import com.davils.kapi.runtime.server.mount
import com.davils.kortex.network.api.authority.server.AuthorityCertificatesRoutes
import com.davils.kortex.network.api.authority.server.AuthorityEnrollmentRoutes
import com.davils.kortex.network.api.authority.server.AuthorityTrustRoutes
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server

internal fun standIn(desk: IssuingDesk): Addon<UnconfiguredBuilder, Unconfigured, IssuingDesk> =
    createAddon(id = "com.acme.authority") {
        requires(Server)
        extend(Routes, RouteContribution(setOf(Exposure.Bootstrap)) { mount(AuthorityEnrollmentRoutes(desk)) })
        extend(
            Routes,
            RouteContribution(setOf(Exposure.Mesh)) {
                mount(AuthorityCertificatesRoutes(desk))
                mount(AuthorityTrustRoutes(desk))
            },
        )
        start { desk }
    }
