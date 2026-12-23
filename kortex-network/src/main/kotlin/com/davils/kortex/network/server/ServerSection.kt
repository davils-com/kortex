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

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole

private const val SECTION: String = "server"
private const val HTTP_TLS: String = "/http/tls"
private const val MESH_TLS: String = "/mesh/tls"
private const val BOOTSTRAP_TLS: String = "/bootstrap/tls"

private val PROTOCOLS: List<String> = listOf("h2", "http/1.1")

/**
 * The section `server` of the configuration of a service, which configures [Server] from a [ServerModel].
 *
 * ```kotlin
 * val listeners = serverSection(meshTls = credentials.server).prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Server, listeners)
 * }
 * ```
 *
 * The preparation builds the TLS context of every listener the section declares from its key material, with h2 and
 * http/1.1 and without the trust store of the JDK: the public listener with the identity of its material unless it is
 * plaintext, the bootstrap listener without client certificates, and the mesh listener with the certificate of every
 * peer required and authorized by its trust domains. A mesh listener without key material takes [meshTls] instead,
 * such as the server context of the credentials of the agent, so that its context can be renewed in place. Every
 * missing or broken piece of material is reported at once.
 *
 * @param meshTls the context of the mesh listener when the section names no key material for it, or `null`.
 * @return the section.
 * @since 1.0.0
 */
public fun serverSection(meshTls: TlsContext? = null): Section<ServerModel, ServerBuilder> =
    section(configuration<ServerModel>(SECTION) { validated() }, isPlaintext = ::isPlaintext) { model ->
        val http = model.http
        val mesh = model.mesh
        val bootstrap = model.bootstrap
        val publicTls = http?.takeUnless { listener -> listener.isPlaintext }?.let { listener ->
            context(role = TlsRole.Server, material = listener.tls, at = HTTP_TLS) {
                applicationProtocols = PROTOCOLS
            }
        }
        val meshMaterial = mesh?.tls
        val meshContext = meshMaterial?.let { material ->
            meshContext(role = TlsRole.Server, material = material, trustDomains = mesh.trustDomains, at = MESH_TLS)
        }
        val bootstrapTls = bootstrap?.let { listener ->
            context(role = TlsRole.Server, material = listener.tls, at = BOOTSTRAP_TLS) {
                applicationProtocols = PROTOCOLS
            }
        }
        configure {
            drainTimeout = model.drainTimeout
            minimumDeadline = model.minimumDeadline
            http?.let { listener ->
                http {
                    host = listener.host
                    port = Port(listener.port)
                    isTlsDisabled = listener.isPlaintext
                    tls = publicTls
                    handshakeTimeout = listener.handshakeTimeout
                    val chosen = listener.admission
                    if (chosen != null) admission { chosen.applyTo(this) }
                }
            }
            mesh?.let { listener ->
                mesh {
                    host = listener.host
                    port = Port(listener.port)
                    tls = meshContext ?: meshTls
                    handshakeTimeout = listener.handshakeTimeout
                    val chosen = listener.admission
                    if (chosen != null) admission { chosen.applyTo(this) }
                }
            }
            model.ipc?.let { listener ->
                ipc {
                    address = IpcAddress.Named(name = IpcName(listener.name), scope = listener.scope)
                    maxConnections = listener.maxConnections
                    val chosen = listener.admission
                    if (chosen != null) admission { chosen.applyTo(this) }
                }
            }
            bootstrap?.let { listener ->
                bootstrap {
                    host = listener.host
                    port = Port(listener.port)
                    tls = bootstrapTls
                    handshakeTimeout = listener.handshakeTimeout
                }
            }
        }
    }

/**
 * The section `server` for a service whose listeners all take their key material from the configuration; see
 * [serverSection].
 *
 * @since 1.0.0
 */
public val ServerSection: Section<ServerModel, ServerBuilder> = serverSection()

private fun isPlaintext(model: ServerModel): Boolean = model.http?.isPlaintext == true
