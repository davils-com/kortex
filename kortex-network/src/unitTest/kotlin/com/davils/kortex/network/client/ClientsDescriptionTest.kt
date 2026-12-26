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

import com.davils.kaddon.core.Limits
import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val PAYMENTS: String = "payments"
private const val AUTHORITY: String = "authority"
private const val CONTROL_PLANE: String = "control-plane"
private const val LEDGER: String = "ledger"
private const val MESH_HOST: String = "10.0.0.7"
private const val TARGET_PATH: String = "targets[\"payments\"]"
private const val MESH_PORT: Int = 9443

private val local: IpcAddress = IpcAddress.Named(IpcName(PAYMENTS))
private val meshPort: Port = Port(MESH_PORT)

private fun refusalsOf(configure: ClientsBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = ClientsBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class ClientsDescriptionTest : FunSpec({
    context("the defaults") {
        test("balance by the power of two choices, prefer IPC and leave out an endpoint after three failures") {
            val configuration = ClientsBuilder().build()
            configuration.balancing shouldBe Balancing.PowerOfTwo
            configuration.isIpcPreferred shouldBe true
            configuration.ejectionFailures shouldBe ClientsBuilder.DEFAULT_FAILURES
            configuration.ejection shouldBe ClientsBuilder.DEFAULT_EJECTION
            configuration.timeouts shouldBe Timeouts.DEFAULT
            configuration.targets.keys.shouldBeEmpty()
            configuration.discovery shouldBe null
            configuration.tls shouldBe null
            configuration.toString() shouldBe "ClientsConfiguration(targets=[], balancing=PowerOfTwo)"
        }
    }

    context("a target") {
        test("keeps its endpoints in order and its own TLS context") {
            val pki = TestPki.create()
            val own = pki.meshClient(service = "orders", peer = PAYMENTS)
            val builder = ClientsBuilder()
            builder.target(PAYMENTS) {
                tls = own
                mesh(host = MESH_HOST, port = meshPort)
                ipc(local)
            }
            val configuration = builder.build()
            val target = checkNotNull(configuration.targets[PAYMENTS])
            target.service shouldBe PAYMENTS
            target.endpoints shouldBe listOf(Endpoint.Mesh(MESH_HOST, meshPort), Endpoint.Ipc(local))
            target.tls shouldBe own
            configuration.tlsOf(PAYMENTS) shouldBe own
            configuration.tlsOf(LEDGER) shouldBe null
            target.toString() shouldContain PAYMENTS
        }

        test("must have a name of a service") {
            refusalsOf { target("Payments") { ipc(local) } } shouldBe
                listOf("targets[\"Payments\"].service" to ViolationCodes.INVALID_SERVICE)
            val tooLong = "p".repeat(Limits.MAX_NAME_LENGTH + 1)
            refusalsOf { target(tooLong) { ipc(local) } } shouldBe
                listOf("targets[\"$tooLong\"].service" to ViolationCodes.INVALID_SERVICE)
        }

        test("carries its own name as its identity unless it names another service") {
            val builder = ClientsBuilder()
            builder.target(AUTHORITY) {
                identity = CONTROL_PLANE
                ipc(local)
            }
            builder.target(PAYMENTS) { ipc(local) }
            val configuration = builder.build()
            configuration.identityOf(AUTHORITY) shouldBe CONTROL_PLANE
            configuration.identityOf(PAYMENTS) shouldBe PAYMENTS
            configuration.identityOf(LEDGER) shouldBe LEDGER
            val refused = refusalsOf {
                target(PAYMENTS) {
                    identity = "Control/Plane"
                    ipc(local)
                }
            }
            refused shouldBe listOf("$TARGET_PATH.identity" to ViolationCodes.INVALID_SERVICE)
        }

        test("needs an endpoint unless there is a discovery") {
            refusalsOf { target(PAYMENTS) { } } shouldBe listOf(TARGET_PATH to ViolationCodes.NO_ENDPOINT)
            refusalsOf {
                discovery = Discovery { emptyList() }
                target(PAYMENTS) { }
            }.shouldBeEmpty()
        }

        test("on the mesh needs a TLS context") {
            refusalsOf { target(PAYMENTS) { mesh(host = MESH_HOST, port = meshPort) } } shouldBe
                listOf(TARGET_PATH to ViolationCodes.TLS_REQUIRED)
        }

        test("is described once") {
            refusalsOf {
                target(PAYMENTS) { ipc(local) }
                target(PAYMENTS) { ipc(local) }
            } shouldBe listOf(TARGET_PATH to ViolationCode.DUPLICATE)
        }
    }

    context("the TLS context") {
        test("must be of the client role, authorize the servers and leave out the trust of the JDK") {
            val pki = TestPki.create()
            val server = pki.meshServer(PAYMENTS)
            refusalsOf { tls = server } shouldBe listOf("tls" to ViolationCodes.TLS_MISMATCH)
            val unauthorized = pki.context(role = TlsRole.Client, isSystemIncluded = true)
            refusalsOf { tls = unauthorized } shouldBe listOf(
                "tls" to ViolationCodes.TLS_MISMATCH,
                "tls" to ViolationCodes.TLS_MISMATCH,
            )
            refusalsOf {
                target(PAYMENTS) {
                    tls = server
                    ipc(local)
                }
            } shouldBe listOf(TARGET_PATH to ViolationCodes.TLS_MISMATCH)
        }
    }

    context("the ejection") {
        test("refuses failures and durations out of their range") {
            refusalsOf {
                ejectionFailures = 0
                ejection = Duration.ZERO
            } shouldContainExactlyInAnyOrder listOf(
                "ejectionFailures" to ViolationCodes.OUT_OF_RANGE,
                "ejection" to ViolationCodes.OUT_OF_RANGE,
            )
            refusalsOf {
                ejectionFailures = ClientsBuilder.MAX_FAILURES + 1
                ejection = ClientsBuilder.MAX_EJECTION + 1.minutes
            }.size shouldBe 2
            refusalsOf {
                ejectionFailures = ClientsBuilder.MAX_FAILURES
                ejection = ClientsBuilder.MAX_EJECTION
            }.shouldBeEmpty()
        }
    }

    context("an evaluated builder") {
        test("refuses every change") {
            val builder = ClientsBuilder()
            builder.tls shouldBe null
            builder.discovery shouldBe null
            TargetBuilder(PAYMENTS).tls shouldBe null
            builder.build()
            shouldThrow<IllegalStateException> { builder.tls = null }
            shouldThrow<IllegalStateException> { builder.discovery = null }
            shouldThrow<IllegalStateException> { builder.balancing = Balancing.RoundRobin }
            shouldThrow<IllegalStateException> { builder.isIpcPreferred = false }
            shouldThrow<IllegalStateException> { builder.ejectionFailures = 1 }
            shouldThrow<IllegalStateException> { builder.ejection = 1.minutes }
            shouldThrow<IllegalStateException> { builder.timeouts { } }
            shouldThrow<IllegalStateException> { builder.target(PAYMENTS) { } }
            val target = TargetBuilder(PAYMENTS)
            target.build()
            shouldThrow<IllegalStateException> { target.tls = null }
            shouldThrow<IllegalStateException> { target.mesh(host = MESH_HOST, port = meshPort) }
            shouldThrow<IllegalStateException> { target.ipc(local) }
        }
    }
})
