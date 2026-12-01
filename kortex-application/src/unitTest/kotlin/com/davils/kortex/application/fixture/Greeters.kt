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

package com.davils.kortex.application.fixture

import com.davils.knot.configuration.core.configuration
import com.davils.kortex.configuration.Section
import com.davils.kortex.configuration.section
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.createPlugin
import com.davils.krypt.tls.TlsRole
import kotlinx.coroutines.CompletableDeferred

internal const val CERTIFICATES: String = "greeter/client.pem"
internal const val KEY: String = "greeter/client.key"
internal const val ANCHOR: String = "greeter/ca.pem"
internal const val UNBOUND: String = "unbound"

internal fun greeter(greeted: CompletableDeferred<Greeted>): Plugin<GreeterBuilder, GreeterSettings, GreeterSettings> =
    createPlugin(name = "greeter", configuration = ::GreeterBuilder) {
        val settings = configuration
        start {
            greeted.complete(Greeted(settings, shutdown))
            settings
        }
    }

internal val GreeterSection: Section<GreeterModel, GreeterBuilder> = section(
    definition = configuration<GreeterModel>("greeter"),
    isPlaintext = GreeterModel::isPlaintext,
) { model ->
    val isSecured = model.tls.identity != null || model.tls.anchors.isNotEmpty()
    val context = model.tls.takeIf { isSecured }?.let { material -> context(TlsRole.Client, material, at = "/tls") }
    val token = model.token?.let(::secretText)
    if (model.greeting == UNBOUND) unbound("/greeting")
    configure {
        greeting = model.greeting
        port = model.port
        this.token = token
        tls = context
    }
}
