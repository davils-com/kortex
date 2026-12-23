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
import com.davils.kaddon.core.HostState
import com.davils.kortex.agent.fixture.CONTROL_PLANE
import com.davils.kortex.agent.fixture.Member
import com.davils.kortex.agent.fixture.OPERATOR
import com.davils.kortex.agent.fixture.PAY_PATH
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.agent.fixture.paying
import com.davils.kortex.agent.fixture.value
import com.davils.kortex.core.Service
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleet
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDrainInstanceResult
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.standard.Health
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 120_000L
private const val PAYMENTS: String = "payments"

private val patience = 30.seconds
private val poll = 50.milliseconds

private suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

private val settling: AgentBuilder.() -> Unit = { settle = AgentBuilder.DEFAULT_SETTLE }

private val payable: HostBuilder.() -> Unit = {
    install(Health)
    install(paying())
}

private val wanted: ControlPlaneFleet = ControlPlaneFleet(
    metadata = ControlPlaneMetadata(name = PAYMENTS),
    replicas = 2,
    minReady = 1,
)

private val allowed: ControlPlaneAccessPolicy = ControlPlaneAccessPolicy(
    metadata = ControlPlaneMetadata(name = "operator-to-payments"),
    target = PAYMENTS,
    sources = listOf(OPERATOR),
)

private fun Service.instanceName(): String = identity.instance.toString()

class DrainIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a service whose instance the operator drains") {
        test("loses no call, stops the instance and keeps the one its fleet needs") {
            val root = Root.create()
            root.withControlPlane(validity = 1.minutes) { node ->
                node.registry.put(wanted).value()
                node.registry.put(allowed).value()

                suspend fun conditionIs(condition: ControlPlaneFleetCondition): Boolean {
                    val fleets = node.registry.fleets()
                    val fleet = fleets.value().single()
                    return fleet.status?.condition == condition
                }
                root.withMember(PAYMENTS, node, Member(agent = settling, extra = payable)) { first ->
                    root.withMember(PAYMENTS, node, Member(extra = payable)) { second ->
                        root.withMember(OPERATOR, node) { operator ->
                            val clients = checkNotNull(operator.addon(Clients))
                            val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
                            val discovery = checkNotNull(checkNotNull(operator.addon(Agent)).discovery)

                            suspend fun pay(): HttpStatusCode {
                                val payments = clients.http(PAYMENTS)
                                return payments.get("https://$PAYMENTS$PAY_PATH").status
                            }
                            awaitThat { discovery.endpoints(PAYMENTS).size == 2 && pay() == HttpStatusCode.OK }
                            awaitThat { conditionIs(ControlPlaneFleetCondition.MET) }
                            instances
                                .drainInstance(first.instanceName())
                                .shouldBeInstanceOf<ControlPlaneDrainInstanceResult.NoContent>()
                            withTimeout(patience) {
                                while (first.host.state.value != HostState.Stopped) pay() shouldBe HttpStatusCode.OK
                            }
                            awaitThat { conditionIs(ControlPlaneFleetCondition.DEGRADED) }
                            discovery.endpoints(PAYMENTS) shouldHaveSize 1
                            instances
                                .drainInstance(second.instanceName())
                                .shouldBeInstanceOf<ControlPlaneDrainInstanceResult.Conflict>()
                            second.host.state.value shouldBe HostState.Running
                            pay() shouldBe HttpStatusCode.OK
                        }
                    }
                }
            }
        }
    }
})
