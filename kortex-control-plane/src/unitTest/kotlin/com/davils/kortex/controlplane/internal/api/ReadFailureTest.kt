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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS_ID
import com.davils.kortex.controlplane.fixture.fleetOf
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.CONFLICT
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutConfigResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutFleetResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRolloutResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.JsonPrimitive

private const val NAME: String = "orders-canary"
private const val TENTH: Int = 1_000

private val rollout: ControlPlaneRollout = ControlPlaneRollout(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    canary = "2.0.0",
    steps = listOf(ControlPlaneRolloutStep(weight = TENTH)),
)

private val config: ControlPlaneConfig = ControlPlaneConfig(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    section = "clients",
    patch = mapOf("ejectionFailures" to JsonPrimitive(1)),
)

private suspend fun <R> asCaller(id: String, block: suspend () -> R): R = withPrincipal(principal(id)) { block() }

class ReadFailureTest : FunSpec({
    context("an instance whose entry cannot be read") {
        test("is not registered, so that no service takes over the entry of another one") {
            withCaches { parts ->
                val api = InstancesApi { parts }
                val registered = asCaller(ORDERS_ID) { api.putInstance(FIRST, instanceOf(FIRST)) }
                val kept = registered.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>().body
                val taken = kept.copy(spec = kept.spec.copy(service = "payments"))
                (parts.client as BrokenEtcd).rangesToFail = 1
                asCaller(PAYMENTS_ID) { api.putInstance(FIRST, taken) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.ServiceUnavailable>()
                parts.instances
                    .get(FIRST)
                    .getOrNull()
                    ?.resource shouldBe kept
                asCaller(PAYMENTS_ID) { api.putInstance(FIRST, taken) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.Forbidden>()
            }
        }
    }

    context("an instance that cannot be written") {
        test("leaves no lease behind") {
            withCaches { parts ->
                (parts.client as BrokenEtcd).failing = setOf(CONFLICT)
                asCaller(ORDERS_ID) { InstancesApi { parts }.putInstance(FIRST, instanceOf(FIRST)) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.Conflict>()
                parts.client.leases
                    .leases()
                    .size shouldBe 0
            }
        }
    }

    context("a resource with a status of the control plane that cannot be read") {
        test("is neither replaced nor deleted") {
            withCaches { parts ->
                val broken = parts.client as BrokenEtcd
                val rollouts = RolloutsApi { parts }
                val put = asCaller(OPERATOR) { rollouts.putRollout(NAME, rollout) }
                val progressing = put.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                broken.rangesToFail = 1
                asCaller(OPERATOR) { rollouts.putRollout(NAME, progressing) }
                    .shouldBeInstanceOf<ControlPlanePutRolloutResponse.ServiceUnavailable>()
                broken.rangesToFail = 1
                asCaller(OPERATOR) { rollouts.deleteRollout(NAME, null) }
                    .shouldBeInstanceOf<ControlPlaneDeleteRolloutResponse.ServiceUnavailable>()
                parts.rollouts
                    .get(NAME)
                    .getOrNull()
                    ?.resource shouldBe progressing
                broken.rangesToFail = 1
                asCaller(OPERATOR) { ConfigsApi { parts }.putConfig(NAME, config) }
                    .shouldBeInstanceOf<ControlPlanePutConfigResponse.ServiceUnavailable>()
                broken.rangesToFail = 1
                asCaller(OPERATOR) { FleetsApi { parts }.putFleet(ORDERS, fleetOf(replicas = 2, minReady = 1)) }
                    .shouldBeInstanceOf<ControlPlanePutFleetResponse.ServiceUnavailable>()
            }
        }
    }
})
