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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 360_000L
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val KILLED: Int = 2
private const val PAUSED: Int = 1

private val patience = 90.seconds
private val poll = 100.milliseconds
private val outage = 8.seconds
private val validity = 60.seconds
private val names: List<String> = (1..3).map { number -> "control-plane-$number" }
private val policy: ControlPlaneAccessPolicy = ControlPlaneAccessPolicy(
    metadata = ControlPlaneMetadata(name = "orders-to-payments"),
    target = PAYMENTS,
    sources = listOf(ORDERS),
)
private val payments: Member = Member(extra = { paymentAddons() })

private fun HostBuilder.paymentAddons() {
    install(Health)
    install(paying())
}

private suspend fun ServiceClients.isPaying(): Boolean {
    val answer = attempted { http(PAYMENTS).get("https://$PAYMENTS$PAY_PATH") }.getOrNull()
    return answer?.status == HttpStatusCode.OK
}

private suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

private suspend fun ServiceClients.failuresDuring(span: Duration): Int {
    val end = TimeSource.Monotonic.markNow() + span
    var failures = 0
    while (end.hasNotPassedNow()) {
        if (!isPaying()) failures += 1
        delay(poll)
    }
    return failures
}

private suspend fun List<ControlPlaneNode>.accept(rule: ControlPlaneAccessPolicy) {
    val registry = last().registry
    awaitThat { registry.put(rule).getOrNull() != null }
}

class ClusterIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a mesh on a control plane of three instances on etcd of three members").config(
        enabledIf = { Docker.isAvailable },
    ) {
        test("keeps serving while etcd lost its quorum to a killed and a paused member and recovers with the quorum") {
            val root = Root.create()
            root.withCluster(names = names, validity = validity) { nodes, etcd ->
                nodes.accept(policy)
                root.withMember(PAYMENTS, nodes, payments) { _ ->
                    root.withMember(ORDERS, nodes) { orders ->
                        val clients = checkNotNull(orders.addon(Clients))
                        val discovery = checkNotNull(checkNotNull(orders.addon(Agent)).discovery)
                        awaitThat { clients.isPaying() }
                        etcd.kill(KILLED)
                        etcd.pause(PAUSED)
                        clients.failuresDuring(outage) shouldBe 0
                        etcd.unpause(PAUSED)
                        root.withMember(PAYMENTS, nodes, payments) { _ ->
                            awaitThat { discovery.endpoints(PAYMENTS).size == 2 }
                        }
                        awaitThat { clients.isPaying() }
                    }
                }
            }
        }

        test("keeps serving every call while every instance of the control plane is down") {
            val root = Root.create()
            root.withCluster(names = names, validity = validity) { nodes, _ ->
                nodes.accept(policy)
                root.withMember(PAYMENTS, nodes, payments) { _ ->
                    root.withMember(ORDERS, nodes) { orders ->
                        val clients = checkNotNull(orders.addon(Clients))
                        val discovery = checkNotNull(checkNotNull(orders.addon(Agent)).discovery)
                        awaitThat { clients.isPaying() }
                        nodes.forEach { node -> node.service.stop() }
                        clients.failuresDuring(outage) shouldBe 0
                        discovery.endpoints(PAYMENTS).size shouldBe 1
                    }
                }
            }
        }
    }
})
