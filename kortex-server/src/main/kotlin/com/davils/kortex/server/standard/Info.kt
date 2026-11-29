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

package com.davils.kortex.server.standard

import com.davils.kapi.runtime.server.mount
import com.davils.kortex.core.ServiceIdentity
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.server.Exposure
import com.davils.kortex.server.RouteContribution
import com.davils.kortex.server.Routes
import com.davils.kortex.server.internal.standard.IdentityInfo
import com.davils.kortex.server.system.server.SystemInfoRoutes

/**
 * Who a service is, as `openapi.yaml` of `kortex-server` documents it: `GET /info` answers its name, its version and
 * its instance. Served on every kind of listener by default.
 *
 * @since 1.0.0
 */
public val Info: Plugin<EndpointBuilder, EndpointConfiguration, ServiceIdentity> =
    createPlugin(name = "info", configuration = { EndpointBuilder(Exposure.entries.toSet()) }) {
        val routes = SystemInfoRoutes(IdentityInfo(identity))
        contribute(Routes, RouteContribution(configuration.exposures) { mount(routes) })
        start { identity }
    }
