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
import com.davils.kore.core.failure.attempted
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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 240_000L
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val RENAMED: String = "eu-1"
private const val CALLS: Int = 40

private val patience = 45.seconds
private val poll = 100.milliseconds
private val lasting: AgentBuilder.() -> Unit = { instanceTtl = 60.seconds }
private val payments: Member = Member(isDiscovering = false, agent = lasting, extra = { paymentAddons() })
private val policy: ControlPlaneAccessPolicy = ControlPlaneAccessPolicy(
    metadata = ControlPlaneMetadata(name = "orders-to-payments"),
    target = PAYMENTS,
    sources = listOf(ORDERS),
)

private fun HostBuilder.paymentAddons() {
    install(Health)
    install(paying())
}

private suspend fun ServiceClients.isPaying(): Boolean {
    val answer = attempted { http(PAYMENTS).get("https://$PAYMENTS$PAY_PATH") }.getOrNull()
    return answer?.status == HttpStatusCode.OK
}

private suspend fun ServiceClients.failures(): Int = List(CALLS) {
    delay(poll)
    isPaying()
}.count { isPaid -> !isPaid }

private suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

class RenamedCellIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("running services whose control plane comes back with another cell and region") {
        listOf(false, true).forEach { isFederated ->
            test("reach each other before and after a rollout of the target, federated: $isFederated") {
                val root = Root.create()
                root.withControlPlaneOn(validity = 20.seconds) { former, etcd ->
                    root.withMember(PAYMENTS, former, payments) { replaced ->
                        root.withMember(ORDERS, former, Member(agent = lasting)) { orders ->
                            val clients = checkNotNull(orders.addon(Clients))
                            val discovery = checkNotNull(checkNotNull(orders.addon(Agent)).discovery)
                            former.registry.put(policy).value()
                            awaitThat { clients.isPaying() }
                            val port = former.meshPort
                            former.service.stop()
                            root.withRestartedControlPlane(
                                etcd = etcd,
                                validity = 20.seconds,
                                meshPort = port,
                                extra = {
                                    cell = RENAMED
                                    region = "eu"
                                    if (isFederated) {
                                        crypto = root.crypto
                                        federationRoots = listOf(root.certificate)
                                    }
                                },
                            ) { renamed ->
                                clients.failures() shouldBe 0
                                awaitThat { discovery.cell == RENAMED }
                                root.withMember(PAYMENTS, renamed, payments) { _ ->
                                    awaitThat { discovery.endpoints(PAYMENTS).toSet().size >= 2 }
                                    replaced.stop()
                                    delay(2.seconds)
                                    clients.failures() shouldBe 0
                                }
                            }
                        }
                    }
                }
            }
        }
    }
})
