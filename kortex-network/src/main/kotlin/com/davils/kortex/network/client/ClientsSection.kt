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

package com.davils.kortex.network.client

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section
import com.davils.kortex.network.internal.HostAddress
import com.davils.krypt.tls.TlsRole

private const val SECTION: String = "clients"
private const val TLS: String = "/tls"

/**
 * The section `clients` of the configuration of a service, which configures [Clients] from a [ClientsModel].
 *
 * ```kotlin
 * val calls = ClientsSection.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Clients, calls) {
 *         tls = credentials.client
 *         discovery = found
 *     }
 * }
 * ```
 *
 * The preparation builds the TLS context of a client of the mesh from the key material of the section, with h2 and
 * http/1.1, every called service authorized by its trust domains and without the trust store of the JDK; without key
 * material the section sets no context and leaves it to the code. Every missing or broken piece of material is
 * reported at once. What the caller of `install` sets afterwards overrides the section.
 *
 * @since 1.0.0
 */
public val ClientsSection: Section<ClientsModel, ClientsBuilder> =
    section(configuration<ClientsModel>(SECTION) { validated() }) { model ->
        val context = model.tls?.let { material ->
            meshContext(role = TlsRole.Client, material = material, trustDomains = model.trustDomains, at = TLS)
        }
        configure {
            context?.let { found -> tls = found }
            balancing = model.balancing
            isIpcPreferred = model.isIpcPreferred
            ejectionFailures = model.ejectionFailures
            ejection = model.ejection
            timeouts { model.timeouts.applyTo(this) }
            val shared = model.resilience
            if (shared != null) resilience { shared.applyTo(this) }
            val placing = model.locality
            if (placing != null) locality { placing.applyTo(this) }
            model.targets.forEach { (service, target) ->
                target(service) {
                    target.hosts.mapNotNull(HostAddress::parseOrNull).forEach { address ->
                        mesh(host = address.host, port = address.port(Port(target.port)))
                    }
                    target.ipc?.let { name -> ipc(IpcAddress.Named(name = IpcName(name), scope = target.ipcScope)) }
                    val own = target.resilience
                    if (own != null) resilience { own.applyTo(this) }
                    val near = target.locality
                    if (near != null) locality { near.applyTo(this) }
                }
            }
        }
    }
