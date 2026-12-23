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

package com.davils.kortex.controlplane.internal.fleet

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.fleetOf
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withEtcdParts
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Stored
import com.davils.kortex.fixture.etcd.CONFLICT
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.minutes

private const val SPEC_TIMEOUT: Long = 60_000L
private const val THIRD: String = "third"
private const val ROUNDS: Int = 20

private suspend fun Parts.storedOf(name: String): Stored<ControlPlaneInstance> =
    checkNotNull(instances.get(name).getOrNull())

private suspend fun Parts.isDraining(name: String): Boolean {
    val status = storedOf(name).resource.status
    return status.draining == true
}

private suspend fun Parts.order(name: String): Outcome<Unit, ControlPlaneFailure> =
    drains.order(name = name, by = OPERATOR)

class DrainsTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("an order to drain an instance") {
        test("stands once, keeps the lease of the instance and names who gave it") {
            val seen = mutableListOf<ControlPlaneEvent>()
            withEtcdParts(report = { event -> seen += event }) { parts, _, _ ->
                val leases = parts.client.leases
                val lease = leases.grant(1.minutes).id
                parts.instances.put(resource = instanceOf(FIRST), lease = lease)
                parts.order(FIRST) shouldBe Outcome.Success(Unit)
                parts.order(FIRST) shouldBe Outcome.Success(Unit)
                parts.isDraining(FIRST) shouldBe true
                parts.storedOf(FIRST).lease shouldBe lease
                seen.map { event -> event.toString() } shouldBe listOf("DrainOrdered(first, orders, by=$OPERATOR)")
            }
        }

        test("is refused when it leaves fewer ready instances than the fleet needs, and only then") {
            withParts { parts, _ ->
                parts.fleets.put(fleetOf(replicas = 3, minReady = 1))
                parts.instances.put(instanceOf(FIRST))
                parts.instances.put(instanceOf(SECOND))
                parts.instances.put(instanceOf(THIRD, isReady = false))
                parts.instances.put(instanceOf("elsewhere", service = PAYMENTS))
                parts.order(FIRST) shouldBe Outcome.Success(Unit)
                parts.order(SECOND).failureOrNull() shouldBe ControlPlaneFailure.Conflict
                parts.isDraining(SECOND) shouldBe false
                parts.order(THIRD) shouldBe Outcome.Success(Unit)
                parts.order("unknown").failureOrNull() shouldBe ControlPlaneFailure.Missing
            }
        }

        test("never takes two instances at once when the fleet can spare only one") {
            repeat(ROUNDS) {
                withParts { parts, _ ->
                    parts.fleets.put(fleetOf(replicas = 2, minReady = 1))
                    parts.instances.put(instanceOf(FIRST))
                    parts.instances.put(instanceOf(SECOND))
                    val outcomes = coroutineScope {
                        val orders = listOf(FIRST, SECOND).map { name -> async { parts.order(name) } }
                        orders.awaitAll()
                    }
                    outcomes.count { outcome -> outcome is Outcome.Success } shouldBe 1
                    listOf(FIRST, SECOND).count { name -> parts.isDraining(name) } shouldBe 1
                }
            }
        }

        test("gives up when etcd fails or every attempt meets another write") {
            withParts { parts, broken ->
                parts.instances.put(instanceOf(FIRST))
                broken.failing = setOf(CONFLICT)
                parts.order(FIRST).failureOrNull() shouldBe ControlPlaneFailure.Unavailable
                broken.failing = setOf("txn")
                parts.order(FIRST).failureOrNull() shouldBe ControlPlaneFailure.Unavailable
                broken.failing = emptySet()
                repeat(2) { reads ->
                    broken.rangesBeforeFailure = reads + 1
                    parts.order(FIRST).failureOrNull() shouldBe ControlPlaneFailure.Unavailable
                }
                broken.rangesBeforeFailure = Int.MAX_VALUE
                parts.isDraining(FIRST) shouldBe false
            }
        }
    }
})
