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
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.PAYMENTS_ID
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.fleetOf
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetCondition
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFleetStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteFleetResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDrainInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetFleetResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListFleetsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutFleetResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchFleetsResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.first

private const val SPEC_TIMEOUT: Long = 60_000L
private const val WANTED: Int = 4

private val forged: ControlPlaneFleetStatus = ControlPlaneFleetStatus(
    condition = ControlPlaneFleetCondition.MET,
    registered = 9,
    ready = 9,
    draining = 0,
    stale = 0,
    since = 0L,
)

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

private suspend fun <R> asPayments(block: suspend () -> R): R = withPrincipal(principal(PAYMENTS_ID)) { block() }

private fun ControlPlanePutInstanceResponse.orderedTo(): Boolean? {
    val status = shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>().body.status
    return status.draining
}

private fun ControlPlaneHeartbeatInstanceResponse.isDraining(): Boolean? {
    val answer = shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Ok>().body
    return answer.draining
}

class FleetsApiTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the fleets") {
        test("are kept for the operator, with the status of the control plane alone") {
            withParts { parts, _ ->
                val api = FleetsApi { parts }
                val asked = fleetOf(replicas = 3, minReady = 2)
                val put = asOperator { api.putFleet(ORDERS, asked.copy(status = forged)) }
                val written = put.shouldBeInstanceOf<ControlPlanePutFleetResponse.Ok>().body
                written.status shouldBe null
                val counted = checkNotNull(parts.fleets.put(written.copy(status = forged)).getOrNull())
                val again = asOperator { api.putFleet(ORDERS, counted.copy(replicas = WANTED, status = null)) }
                val kept = again.shouldBeInstanceOf<ControlPlanePutFleetResponse.Ok>().body
                kept.status shouldBe forged
                val got = asOperator { api.getFleet(ORDERS, null) }
                    .shouldBeInstanceOf<ControlPlaneGetFleetResponse.Ok>()
                got.body.replicas shouldBe WANTED
                val listed = asOperator { api.listFleets(null, null, null) }
                    .shouldBeInstanceOf<ControlPlaneListFleetsResponse.Ok>()
                listed.body.items.size shouldBe 1
                val watched = asOperator { api.watchFleets(0L) }
                    .shouldBeInstanceOf<ControlPlaneWatchFleetsResponse.Ok>()
                watched.items.first().name shouldBe ORDERS
                asOperator { api.deleteFleet(ORDERS, null) } shouldBe ControlPlaneDeleteFleetResponse.NoContent
            }
        }

        test("are refused when they contradict themselves or name another service, and to every other caller") {
            withParts { parts, _ ->
                val api = FleetsApi { parts }
                val asked = fleetOf(replicas = 1, minReady = 2)
                asOperator { api.putFleet(ORDERS, asked) }.shouldBeInstanceOf<ControlPlanePutFleetResponse.BadRequest>()
                asOperator { api.putFleet(PAYMENTS, fleetOf(replicas = 1, minReady = 1)) }
                    .shouldBeInstanceOf<ControlPlanePutFleetResponse.BadRequest>()
                asOrders { api.putFleet(ORDERS, fleetOf(replicas = 1, minReady = 1)) }
                    .shouldBeInstanceOf<ControlPlanePutFleetResponse.Forbidden>()
                asOrders { api.getFleet(ORDERS, null) }.shouldBeInstanceOf<ControlPlaneGetFleetResponse.Forbidden>()
                asOrders { api.watchFleets(null) }.shouldBeInstanceOf<ControlPlaneWatchFleetsResponse.Forbidden>()
            }
        }
    }

    context("an instance") {
        test("is drained by an operator or a role alone, never by its own service") {
            withParts { parts, _ ->
                val api = InstancesApi { parts }
                asOrders { api.putInstance(FIRST, instanceOf(FIRST)) }
                asOrders { api.drainInstance(FIRST) }.shouldBeInstanceOf<ControlPlaneDrainInstanceResponse.Forbidden>()
                api.drainInstance(FIRST).shouldBeInstanceOf<ControlPlaneDrainInstanceResponse.Forbidden>()
                asPayments { api.drainInstance(FIRST) }
                    .shouldBeInstanceOf<ControlPlaneDrainInstanceResponse.Forbidden>()
                parts.roles.put(
                    roleOf(name = "drainer", kind = ControlPlaneKind.INSTANCES, verb = ControlPlaneVerb.DRAIN),
                )
                parts.roleBindings.put(bindingOf(name = "payments", role = "drainer", subject = PAYMENTS_ID))
                asPayments { api.drainInstance(FIRST) } shouldBe ControlPlaneDrainInstanceResponse.NoContent
                asOperator { api.drainInstance("unknown") }
                    .shouldBeInstanceOf<ControlPlaneDrainInstanceResponse.NotFound>()
            }
        }

        test("learns of the order with its heartbeat and can neither forge nor drop it") {
            withParts { parts, broken ->
                val api = InstancesApi { parts }
                val bare = instanceOf(FIRST)
                val forging = bare.copy(status = bare.status.copy(draining = true))
                asOrders { api.putInstance(FIRST, forging) }.orderedTo() shouldBe null
                asOrders { api.heartbeatInstance(FIRST, null) }.isDraining() shouldBe false
                asOperator { api.drainInstance(FIRST) }
                asOrders { api.heartbeatInstance(FIRST, null) }.isDraining() shouldBe true
                val stored = checkNotNull(parts.instances.get(FIRST).getOrNull()).resource
                val version = stored.metadata.resourceVersion
                asOrders { api.putInstance(FIRST, instanceOf(FIRST, version = version)) }.orderedTo() shouldBe true
                parts.fleets.put(fleetOf(replicas = 1, minReady = 1))
                asOrders { api.putInstance(SECOND, instanceOf(SECOND)) }
                asOperator { api.drainInstance(SECOND) }
                    .shouldBeInstanceOf<ControlPlaneDrainInstanceResponse.Conflict>()
                broken.isBroken = true
                asOperator { api.drainInstance(SECOND) }
                    .shouldBeInstanceOf<ControlPlaneDrainInstanceResponse.ServiceUnavailable>()
                broken.isBroken = false
            }
        }
    }
})
