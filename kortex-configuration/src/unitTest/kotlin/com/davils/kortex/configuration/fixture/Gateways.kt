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

package com.davils.kortex.configuration.fixture

import com.davils.knot.configuration.core.configuration
import com.davils.knot.configuration.core.document.ConfigDocuments
import com.davils.knot.configuration.core.document.DocumentParsing
import com.davils.knot.configuration.core.layer.ConfigLayer
import com.davils.knot.configuration.core.layer.LayerRole
import com.davils.knot.configuration.core.origin.ConfigOrigin
import com.davils.knot.configuration.core.origin.ConfigScope
import com.davils.knot.configuration.core.resolve.Resolution
import com.davils.knot.configuration.core.resolve.resolver
import com.davils.knot.configuration.core.secret.environmentSecrets
import com.davils.knot.environment.Environment
import com.davils.kortex.configuration.Section
import com.davils.kortex.configuration.section
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.krypt.tls.TlsRole

internal const val GATEWAY_FILE: String = "gateway.yaml"

internal val Gateway: Plugin<GatewayBuilder, GatewaySettings, GatewaySettings> =
    createPlugin(name = "gateway", configuration = ::GatewayBuilder) {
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

internal suspend fun gatewayOf(text: String, environment: Environment = Environment.EMPTY): GatewayModel {
    val definition = GatewaySection.definition
    val origin = ConfigOrigin.Document(name = GATEWAY_FILE, scope = ConfigScope.System)
    val parsing = ConfigDocuments.parse(definition, origin, text)
    val document = checkNotNull((parsing as? DocumentParsing.Parsed)?.document) { "The text does not parse" }
    val layer = ConfigLayer(origin = origin, role = LayerRole.Root, content = document.content, document = document)
    val resolver = definition.resolver { secrets(environmentSecrets(environment)) }
    val resolution = resolver.resolve(listOf(layer))
    return checkNotNull((resolution as? Resolution.Resolved)?.value) { "The text does not resolve" }
}
