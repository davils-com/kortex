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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.agent.fixture.ControlPlaneNode
import com.davils.kortex.agent.fixture.Member
import com.davils.kortex.agent.fixture.PAY_PATH
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.agent.fixture.paying
import com.davils.kortex.agent.fixture.withCluster
import com.davils.kortex.fixture.server.Docker
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.server.standard.Health
import com.davils.krypt.asn1.DerInteger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 240_000L
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val CALLS: Int = 40

private val patience = 45.seconds
private val poll = 100.milliseconds
private val names: List<String> = (1..3).map { number -> "control-plane-$number" }

private suspend fun ServiceClients.pay(): HttpResponse = http(PAYMENTS).get("https://$PAYMENTS$PAY_PATH")

private suspend fun ServiceClients.isPaying(): Boolean {
    val answer = attempted { pay() }.getOrNull()
    return answer?.status == HttpStatusCode.OK
}

private suspend fun ControlPlaneNode.accepts(policy: ControlPlaneAccessPolicy): Boolean =
    registry.put(policy).getOrNull() != null

private fun MeshAgent.serial(): DerInteger = credentials.current.identity.certificate.serialNumber

private suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

private suspend fun List<ControlPlaneNode>.leader(): ControlPlaneNode {
    awaitThat { any { node -> node.isLeader } }
    return first { node -> node.isLeader }
}

class FailoverIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a mesh on a control plane of three instances on etcd of three members").config(
        enabledIf = { Docker.isAvailable },
    ) {
        test(
            "keeps registering, finding, guarding and renewing its services when its leader and a member of etcd fail",
        ) {
            val root = Root.create()
            root.withCluster(names = names, validity = 20.seconds) { nodes, etcd ->
                nodes.leader()
                val paymentAddons: HostBuilder.() -> Unit = {
                    install(Health)
                    install(paying())
                }
                val policy = ControlPlaneAccessPolicy(
                    metadata = ControlPlaneMetadata(name = "orders-to-payments"),
                    target = PAYMENTS,
                    sources = listOf(ORDERS),
                )
                awaitThat { nodes.last().accepts(policy) }
                root.withMember(PAYMENTS, nodes, Member(extra = paymentAddons)) { _ ->
                    root.withMember(ORDERS, nodes) { orders ->
                        val agent = checkNotNull(orders.addon(Agent))
                        val clients = checkNotNull(orders.addon(Clients))
                        val discovery = checkNotNull(agent.discovery)
                        awaitThat { discovery.endpoints(PAYMENTS).size == 1 }
                        awaitThat { clients.isPaying() }
                        val failed = nodes.leader()
                        failed.service.stop()
                        etcd.pause(0)
                        val survivors = nodes.filter { node -> node != failed }
                        survivors.leader()
                        root.withMember(PAYMENTS, survivors, Member(extra = paymentAddons)) { _ ->
                            awaitThat { discovery.endpoints(PAYMENTS).size == 2 }
                            awaitThat { clients.isPaying() }
                            val answered = (1..CALLS).map { clients.pay().bodyAsText() }.toSet()
                            answered.size shouldBe 2
                            val before = agent.serial()
                            awaitThat { agent.serial() != before }
                            awaitThat { agent.isRegistered }
                        }
                        awaitThat { discovery.endpoints(PAYMENTS).size == 1 }
                        etcd.unpause(0)
                    }
                }
            }
        }
    }
})
