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

package com.davils.kortex.agent

import com.davils.kaddon.core.HostBuilder
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.agent.fixture.Member
import com.davils.kortex.agent.fixture.PAY_PATH
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.agent.fixture.paying
import com.davils.kortex.agent.fixture.value
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.server.standard.Health
import com.davils.krypt.asn1.DerInteger
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 180_000L
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val BILLING: String = "billing"
private const val CALLS: Int = 40
private const val SUFFIX: Int = 8

private val patience = 30.seconds
private val poll = 100.milliseconds

private suspend fun ServiceClients.pay(): HttpResponse = http(PAYMENTS).get("https://$PAYMENTS$PAY_PATH")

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
                                metadata = ControlPlaneMetadata(name = "orders-to-payments"),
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
