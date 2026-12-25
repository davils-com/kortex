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

package com.davils.kortex.agent

import com.davils.kaddon.core.HostBuilder
import com.davils.kollect.core.health.HealthStatus
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.agent.fixture.AUTHORITY
import com.davils.kortex.agent.fixture.Member
import com.davils.kortex.agent.fixture.PAY_PATH
import com.davils.kortex.agent.fixture.REFUND
import com.davils.kortex.agent.fixture.REFUND_PATH
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.agent.fixture.paying
import com.davils.kortex.agent.fixture.value
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.MeshHandshake
import com.davils.kortex.network.enrollment.MeshKeyTypes
import com.davils.kortex.network.enrollment.renew
import com.davils.kortex.network.server.standard.Health
import com.davils.kortex.network.server.standard.Info
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.core.algorithm.KeyType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 180_000L
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val BILLING: String = "billing"
private const val PAY_URL: String = "https://$PAYMENTS$PAY_PATH"
private const val POLICY: String = "orders-to-payments"
private const val CALLS: Int = 40
private const val SUFFIX: Int = 8

private val patience = 30.seconds
private val poll = 100.milliseconds

private suspend fun ServiceClients.pay(): HttpResponse = http(PAYMENTS).get(PAY_URL)

private fun MeshAgent.serial(): DerInteger = credentials.current.identity.certificate.serialNumber

private suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

class AgentIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("an agent") {
        test("refuses to start with the certificate of another service") {
            val root = Root.create()
            root.withControlPlane(validity = 1.minutes) { node ->
                shouldThrowAny { root.withMember(ORDERS, node, Member(subject = BILLING)) { } }
            }
        }
    }

    context("an instance the control plane refuses") {
        test("reports the refusal of its unknown zone and does not get ready") {
            val root = Root.create()
            root.withControlPlane(validity = 10.minutes) { node ->
                val member = Member(agent = { zone = "nowhere" }, extra = { install(Health) })
                root.withMember(ORDERS, node, member) { orders ->
                    val seen = ConcurrentLinkedQueue<String>()
                    val topic = orders.host.events[AgentEvent.TOPIC]
                    topic.consume(name = "refusals") { handle { envelope -> seen += envelope.payload.toString() } }
                    val health = checkNotNull(orders.addon(Health))
                    awaitThat { health.readiness().status == HealthStatus.Down }
                    checkNotNull(orders.addon(Agent)).isRegistered shouldBe false
                    awaitThat { seen.any { event -> event.startsWith("RegistrationLost") } }
                }
            }
        }
    }

    context("the renewal of a certificate") {
        test("yields one that serves new connections for every allowed type of key") {
            val root = Root.create()
            root.withControlPlane(validity = 10.minutes) { node ->
                root.withMember(ORDERS, node) { orders ->
                    val clients = checkNotNull(orders.addon(Clients))
                    val credentials = checkNotNull(orders.addon(Agent)).credentials
                    val renewing: suspend (KeyType) -> Outcome<Enrolled, EnrollmentFailure> = { type ->
                        renew(clients = clients, crypto = root.crypto, service = AUTHORITY, keyType = type)
                    }
                    val renewed = MeshKeyTypes.allowed.filter { type ->
                        val changed = MeshCredentials.of(root.crypto, renewing(type).value())
                        val isCalling = MeshHandshake.succeeds(client = changed.client, server = credentials.server)
                        isCalling && MeshHandshake.succeeds(client = credentials.client, server = changed.server)
                    }
                    renewed shouldBe MeshKeyTypes.allowed.toList()
                    shouldThrow<IllegalArgumentException> { renewing(KeyType.MlDsa65) }
                }
            }
        }
    }

    context("a policy that names operations") {
        test("opens the named operations and routes and no other route") {
            val root = Root.create()
            root.withControlPlane(validity = 1.minutes) { node ->
                val payments = Member(isDiscovering = false, extra = {
                    install(Info)
                    install(paying())
                })
                root.withMember(PAYMENTS, node, payments) {
                    root.withMember(ORDERS, node) { orders ->
                        val http = checkNotNull(orders.addon(Clients)).http(PAYMENTS)
                        val info = suspend { http.get("https://$PAYMENTS/info").status }
                        val refund = suspend { http.post("https://$PAYMENTS$REFUND_PATH").status }
                        val policy = ControlPlaneAccessPolicy(
                            metadata = ControlPlaneMetadata(name = POLICY),
                            target = PAYMENTS,
                            sources = listOf(ORDERS),
                            operations = listOf("info"),
                        )
                        val discovery = checkNotNull(checkNotNull(orders.addon(Agent)).discovery)
                        awaitThat { discovery.endpoints(PAYMENTS).isNotEmpty() }
                        val written = node.registry.put(policy).value()
                        awaitThat { info() == HttpStatusCode.OK }
                        refund() shouldBe HttpStatusCode.Forbidden
                        http.get(PAY_URL).status shouldBe HttpStatusCode.Forbidden
                        node.registry.put(written.copy(operations = listOf(REFUND))).value()
                        awaitThat { refund() == HttpStatusCode.OK }
                        info() shouldBe HttpStatusCode.Forbidden
                        http.get(PAY_URL).status shouldBe HttpStatusCode.Forbidden
                    }
                }
            }
        }
    }

    context("the services of a mesh") {
        test("find, balance and guard each other, renew their certificates and forget a stopped instance") {
            val root = Root.create()
            root.withControlPlane(validity = 6.seconds) { node ->
                val paymentAddons: HostBuilder.() -> Unit = {
                    install(Health)
                    install(paying())
                }
                val random = UUID.randomUUID().toString()
                val suffix = random.take(SUFFIX)
                val local = IpcAddress.Named(IpcName("kortex-agent-$suffix"))
                val first = Member(isDiscovering = false, extra = paymentAddons)
                val second = Member(
                    server = { ipc { address = local } },
                    agent = { hostId = "node-b" },
                    extra = paymentAddons,
                )
                root.withMember(PAYMENTS, node, first) { firstPayments ->
                    root.withMember(ORDERS, node, Member(agent = { hostId = "node-c" })) { orders ->
                        val agent = checkNotNull(orders.addon(Agent))
                        val clients = checkNotNull(orders.addon(Clients))
                        val discovery = checkNotNull(agent.discovery)
                        root.withMember(PAYMENTS, node, second) { _ ->
                            awaitThat { discovery.endpoints(PAYMENTS).size == 2 }
                            agent.isSynced shouldBe true
                            agent.isRegistered shouldBe true
                            agent.isReportedReady shouldBe true
                            agent.toString() shouldContain ORDERS
                            clients.pay().status shouldBe HttpStatusCode.Forbidden
                            val policy = ControlPlaneAccessPolicy(
                                metadata = ControlPlaneMetadata(name = POLICY),
                                target = PAYMENTS,
                                sources = listOf(ORDERS),
                            )
                            node.registry.put(policy).value()
                            awaitThat { clients.pay().status == HttpStatusCode.OK }
                            val answered = (1..CALLS).map { clients.pay().bodyAsText() }.toSet()
                            answered.size shouldBe 2
                            root.withMember(BILLING, node, Member(agent = { isAccessEnforced = false })) { billing ->
                                val stranger = checkNotNull(billing.addon(Clients))
                                awaitThat { checkNotNull(billing.addon(Agent)).isSynced }
                                stranger.pay().status shouldBe HttpStatusCode.Forbidden
                            }
                        }
                        awaitThat { discovery.endpoints(PAYMENTS).size == 1 }
                        val before = agent.serial()
                        awaitThat { agent.serial() != before }
                        agent.credentials.toString() shouldContain ORDERS
                        clients.pay().status shouldBe HttpStatusCode.OK
                        val paid = checkNotNull(firstPayments.addon(Agent))
                        paid.credentials.subject shouldNotBe agent.credentials.subject
                    }
                }
            }
        }
    }
})
