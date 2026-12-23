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

package com.davils.kortex.core.configuration.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.konfig.core.configuration
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section
import com.davils.krypt.tls.TlsRole

internal const val CERTIFICATES: String = "gateway/client.pem"
internal const val KEY: String = "gateway/client.key"
internal const val ANCHOR: String = "gateway/ca.pem"

internal val Gateway: Addon<GatewayBuilder, GatewaySettings, GatewaySettings> =
    createAddon(id = "com.acme.gateway", configuration = ::GatewayBuilder) {
        val settings = configuration
        start { settings }
    }

internal val GatewaySection: Section<GatewayModel, GatewayBuilder> =
    section(configuration<GatewayModel>("gateway")) { model ->
        val context = context(TlsRole.Client, model.tls, at = "/tls")
        val password = model.password?.let(::secretText)
        configure {
            host = model.host
            port = model.port
            this.password = password
            tls = context
        }
    }
