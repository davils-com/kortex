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

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.server.standard.EndpointBuilder
import com.davils.kortex.network.server.standard.HealthBuilder
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.peer.SpiffeAuthorizer
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds

private const val HTTP_TLS: String = "http.tls"
private const val SERVICE: String = "orders"

private fun refusalsOf(configure: ServerBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = ServerBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

private fun warningsOf(configure: ServerBuilder.() -> Unit): List<ViolationCode> {
    val builder = ServerBuilder()
    builder.configure()
    return builder.validate().warnings.map { violation -> violation.code }
}

private const val MESH_TLS: String = "mesh.tls"
private const val BOOTSTRAP_TLS: String = "bootstrap.tls"

private val orders: IpcAddress = IpcAddress.Named(IpcName("orders"))
private const val PORT: Int = 9000
private const val DEFAULT_PORT: Int = 8443

class ServerDescriptionTest : FunSpec({
    context("a server") {
        test("needs a listener and a drain timeout within its range") {
            refusalsOf { drainTimeout = Duration.ZERO } shouldContainExactlyInAnyOrder listOf(
                "" to ViolationCodes.NO_LISTENER,
                "drainTimeout" to ViolationCodes.INVALID_DURATION,
            )
            refusalsOf {
                ipc { address = orders }
                drainTimeout = ServerBuilder.MAX_DRAIN_TIMEOUT * 2
            } shouldBe listOf("drainTimeout" to ViolationCodes.INVALID_DURATION)
        }

        test("needs a least deadline between zero and ten seconds") {
            refusalsOf {
                ipc { address = orders }
                minimumDeadline = ServerBuilder.MAX_MINIMUM_DEADLINE
            } shouldBe emptyList()
            refusalsOf {
                ipc { address = orders }
                minimumDeadline = Duration.ZERO
            } shouldBe emptyList()
            refusalsOf {
                ipc { address = orders }
                minimumDeadline = ServerBuilder.MAX_MINIMUM_DEADLINE + 1.milliseconds
            } shouldBe listOf("minimumDeadline" to ViolationCodes.INVALID_DURATION)
            refusalsOf {
                ipc { address = orders }
                minimumDeadline = (-1).milliseconds
            } shouldBe listOf("minimumDeadline" to ViolationCodes.INVALID_DURATION)
        }

        test("needs timeouts for headers and bodies within their bounds") {
            refusalsOf {
                ipc { address = orders }
                headersTimeout = 1.milliseconds
                bodyTimeout = ServerBuilder.MAX_BODY_TIMEOUT
            } shouldBe emptyList()
            refusalsOf {
                ipc { address = orders }
                headersTimeout = ServerBuilder.MAX_HEADERS_TIMEOUT + 1.milliseconds
                bodyTimeout = ServerBuilder.MAX_BODY_TIMEOUT + 1.milliseconds
            } shouldBe listOf(
                "headersTimeout" to ViolationCodes.INVALID_DURATION,
                "bodyTimeout" to ViolationCodes.INVALID_DURATION,
            )
            refusalsOf {
                ipc { address = orders }
                headersTimeout = Duration.ZERO
                bodyTimeout = Duration.ZERO
            } shouldBe listOf(
                "headersTimeout" to ViolationCodes.INVALID_DURATION,
                "bodyTimeout" to ViolationCodes.INVALID_DURATION,
            )
        }

        test("needs a number of handshakes within its bounds") {
            refusalsOf {
                ipc { address = orders }
                maxHandshakes = ServerBuilder.MIN_HANDSHAKES
            } shouldBe emptyList()
            listOf(ServerBuilder.MIN_HANDSHAKES - 1, ServerBuilder.MAX_HANDSHAKES + 1).forEach { count ->
                refusalsOf {
                    ipc { address = orders }
                    maxHandshakes = count
                } shouldBe listOf("maxHandshakes" to ViolationCodes.INVALID_HANDSHAKES)
            }
        }

        test("shows its listeners") {
            val builder = ServerBuilder()
            builder.ipc { address = orders }
            builder.build().toString() shouldBe "ServerConfiguration(http=none, ipc=IpcListener(user:orders))"
        }
    }

    context("the public listener") {
        test("needs a TLS context unless TLS is off") {
            refusalsOf { http { } } shouldBe listOf(HTTP_TLS to ViolationCodes.TLS_REQUIRED)
        }

        test("refuses a context of the client role and one that trusts the system") {
            val pki = TestPki.create()
            val client = pki.context(role = TlsRole.Client)
            refusalsOf { http { tls = client } } shouldBe listOf(HTTP_TLS to ViolationCodes.TLS_MISMATCH)
            val trusting = pki.context(role = TlsRole.Server, identity = pki.server(), isSystemIncluded = true)
            refusalsOf { http { tls = trusting } } shouldBe listOf(HTTP_TLS to ViolationCodes.TLS_MISMATCH)
        }

        test("warns when TLS is off and refuses a context while it is off") {
            warningsOf { http { isTlsDisabled = true } } shouldBe listOf(ViolationCodes.TLS_DISABLED)
            val pki = TestPki.create()
            val server = pki.context(role = TlsRole.Server, identity = pki.server())
            refusalsOf {
                http {
                    isTlsDisabled = true
                    tls = server
                }
            } shouldBe listOf(HTTP_TLS to ViolationCodes.TLS_MISMATCH)
        }

        test("refuses a blank host and a handshake timeout out of its range") {
            refusalsOf {
                http {
                    isTlsDisabled = true
                    host = " "
                    handshakeTimeout = Duration.ZERO
                }
            } shouldContainExactlyInAnyOrder listOf(
                "http.host" to ViolationCodes.INVALID_ADDRESS,
                "http.handshakeTimeout" to ViolationCodes.INVALID_DURATION,
            )
            refusalsOf {
                http {
                    isTlsDisabled = true
                    handshakeTimeout = HttpListenerBuilder.MAX_HANDSHAKE_TIMEOUT * 2
                }
            } shouldBe listOf("http.handshakeTimeout" to ViolationCodes.INVALID_DURATION)
        }

        test("keeps what it was given") {
            val builder = ServerBuilder()
            builder.http {
                isTlsDisabled = true
                port = Port(PORT)
            }
            val listener = checkNotNull(builder.build().http)
            listener.port shouldBe Port(PORT)
            listener.host shouldBe HttpListenerBuilder.DEFAULT_HOST
            listener.toString() shouldBe "HttpListener(0.0.0.0:9000, tls=false)"
        }
    }

    context("the mesh listener") {
        test("needs mutual TLS that authorizes every peer") {
            refusalsOf { mesh { } } shouldBe listOf(MESH_TLS to ViolationCodes.TLS_REQUIRED)
            val pki = TestPki.create()
            val oneSided = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE))
            refusalsOf { mesh { tls = oneSided } } shouldBe listOf(
                MESH_TLS to ViolationCodes.TLS_MISMATCH,
                MESH_TLS to ViolationCodes.TLS_MISMATCH,
            )
            val client = pki.context(role = TlsRole.Client) {
                authorizer = SpiffeAuthorizer.trustDomains(pki.bundles, pki.trustDomain)
            }
            refusalsOf { mesh { tls = client } } shouldBe listOf(
                MESH_TLS to ViolationCodes.TLS_MISMATCH,
                MESH_TLS to ViolationCodes.TLS_MISMATCH,
            )
            val trusting = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE), isSystemIncluded = true) {
                clientAuthentication = ClientAuthentication.Required
                authorizer = SpiffeAuthorizer.trustDomains(pki.bundles, pki.trustDomain)
            }
            refusalsOf { mesh { tls = trusting } } shouldBe listOf(MESH_TLS to ViolationCodes.TLS_MISMATCH)
        }

        test("refuses a blank host and a handshake timeout out of its range") {
            refusalsOf {
                mesh {
                    host = " "
                    handshakeTimeout = 999.microseconds
                }
            } shouldContainExactlyInAnyOrder listOf(
                "mesh.host" to ViolationCodes.INVALID_ADDRESS,
                "mesh.handshakeTimeout" to ViolationCodes.INVALID_DURATION,
                MESH_TLS to ViolationCodes.TLS_REQUIRED,
            )
        }

        test("keeps what it was given and hands out its context only when it is valid") {
            val listener = MeshListener(
                host = HttpListenerBuilder.DEFAULT_HOST,
                port = MeshListenerBuilder.DEFAULT_PORT,
                tls = null,
                handshakeTimeout = HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT,
                admission = Admission.MESH,
            )
            shouldThrow<IllegalStateException> { listener.context }
            listener.toString() shouldBe "MeshListener(0.0.0.0:9443)"
            val builder = MeshListenerBuilder()
            builder.tls shouldBe null
            builder.port shouldBe MeshListenerBuilder.DEFAULT_PORT
        }
    }

    context("the bootstrap listener") {
        test("needs TLS of the server role that asks no peer for its certificate") {
            refusalsOf { bootstrap { } } shouldBe listOf(BOOTSTRAP_TLS to ViolationCodes.TLS_REQUIRED)
            val pki = TestPki.create()
            val asking = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE)) {
                clientAuthentication = ClientAuthentication.Required
            }
            refusalsOf { bootstrap { tls = asking } } shouldBe listOf(BOOTSTRAP_TLS to ViolationCodes.TLS_MISMATCH)
            val client = pki.context(role = TlsRole.Client)
            refusalsOf { bootstrap { tls = client } } shouldBe listOf(BOOTSTRAP_TLS to ViolationCodes.TLS_MISMATCH)
            val trusting = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE), isSystemIncluded = true)
            refusalsOf { bootstrap { tls = trusting } } shouldBe listOf(BOOTSTRAP_TLS to ViolationCodes.TLS_MISMATCH)
            val anonymous = pki.context(role = TlsRole.Server, identity = pki.svid(SERVICE))
            refusalsOf { bootstrap { tls = anonymous } } shouldBe emptyList()
        }

        test(
            "refuses a blank host and a handshake timeout out of its range, and hands out its context only when valid",
        ) {
            refusalsOf {
                bootstrap {
                    host = " "
                    handshakeTimeout = 999.microseconds
                }
            } shouldContainExactlyInAnyOrder listOf(
                "bootstrap.host" to ViolationCodes.INVALID_ADDRESS,
                "bootstrap.handshakeTimeout" to ViolationCodes.INVALID_DURATION,
                BOOTSTRAP_TLS to ViolationCodes.TLS_REQUIRED,
            )
            val listener = BootstrapListener(
                host = HttpListenerBuilder.DEFAULT_HOST,
                port = BootstrapListenerBuilder.DEFAULT_PORT,
                tls = null,
                handshakeTimeout = HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT,
            )
            shouldThrow<IllegalStateException> { listener.context }
            listener.toString() shouldBe "BootstrapListener(0.0.0.0:9444)"
            val builder = BootstrapListenerBuilder()
            builder.tls shouldBe null
            builder.port shouldBe BootstrapListenerBuilder.DEFAULT_PORT
            builder.host shouldBe HttpListenerBuilder.DEFAULT_HOST
            builder.handshakeTimeout shouldBe HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT
        }
    }

    context("the IPC listener") {
        test("needs an address and a number of connections within its range") {
            refusalsOf { ipc { maxConnections = 0 } } shouldContainExactlyInAnyOrder listOf(
                "ipc.address" to ViolationCodes.MISSING_ADDRESS,
                "ipc.maxConnections" to ViolationCodes.INVALID_ADDRESS,
            )
            refusalsOf {
                ipc {
                    address = orders
                    maxConnections = IpcListenerBuilder.MAX_CONNECTIONS + 1
                }
            } shouldBe listOf("ipc.maxConnections" to ViolationCodes.INVALID_ADDRESS)
        }

        test("hands out its address only when it is valid") {
            val listener = IpcListener(
                address = null,
                access = IpcListenerBuilder().access,
                maxConnections = 1,
                admission = Admission.IPC,
            )
            shouldThrow<IllegalStateException> { listener.listenAddress }
            listener.toString() shouldBe "IpcListener(missing)"
        }
    }

    context("the standard endpoints") {
        test("need at least one kind of listener") {
            val endpoint = EndpointBuilder(emptySet())
            endpoint.validate().errors.map { violation -> violation.code } shouldBe listOf(ViolationCodes.NO_EXPOSURE)
            val health = HealthBuilder()
            health.exposures = emptySet()
            health.validate().errors.map { violation -> violation.code } shouldBe listOf(ViolationCodes.NO_EXPOSURE)
        }

        test("show where they are served") {
            val endpoint = EndpointBuilder(setOf(Exposure.Ipc))
            endpoint.build().toString() shouldBe "EndpointConfiguration([Ipc])"
            val health = HealthBuilder()
            health.isDetailed = true
            health.build().toString() shouldBe "HealthConfiguration([Public, Mesh, Ipc, Bootstrap], isDetailed=true)"
        }
    }

    context("a contribution of routes") {
        test("needs at least one kind of listener") {
            shouldThrow<IllegalArgumentException> { RouteContribution(emptySet()) { } }
            RouteContribution(setOf(Exposure.Mesh)) { }.toString() shouldBe "RouteContribution([Mesh])"
        }
    }

    context("the listeners of a running service") {
        test("are unknown until they are bound") {
            val listeners = Listeners()
            listeners.httpPort shouldBe null
            listeners.ipcAddress shouldBe null
            listeners.toString() shouldBe "Listeners(http=none, ipc=none)"
            listeners.bindHttp(PORT)
            listeners.bindIpc(orders)
            listeners.toString() shouldBe "Listeners(http=9000, ipc=user:orders)"
        }
    }

    context("the builders") {
        test("show what they were given and their defaults") {
            val http = HttpListenerBuilder()
            http.isTlsDisabled shouldBe false
            http.tls shouldBe null
            HttpListenerBuilder.DEFAULT_PORT shouldBe Port(DEFAULT_PORT)
            HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT.isPositive() shouldBe true
            ServerBuilder.DEFAULT_DRAIN_TIMEOUT.isPositive() shouldBe true
            val ipc = IpcListenerBuilder()
            ipc.address shouldBe null
            ipc.access = IpcListenerBuilder().access
            val endpoint = EndpointBuilder(setOf(Exposure.Ipc))
            endpoint.exposures = setOf(Exposure.Mesh)
            endpoint.build().exposures shouldBe setOf(Exposure.Mesh)
            HealthBuilder().isDetailed shouldBe false
            val server = ServerBuilder()
            server.http { isTlsDisabled = true }
            server.build().toString() shouldBe
                "ServerConfiguration(http=HttpListener(0.0.0.0:8443, tls=false), ipc=none)"
        }
    }
})
