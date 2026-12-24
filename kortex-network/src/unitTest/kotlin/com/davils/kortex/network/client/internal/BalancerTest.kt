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

package com.davils.kortex.network.client.internal

import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kore.core.random.Entropy
import com.davils.kore.core.random.SecureEntropy
import com.davils.kortex.network.client.Balancing
import com.davils.kortex.network.client.Endpoint
import com.davils.kortex.network.client.Locality
import com.davils.kortex.network.client.LocalityBuilder
import com.davils.kortex.network.client.LocalityMode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val FAILURES: Int = 2
private const val PORT: Int = 9443
private const val STEP_DIVISOR: Long = 7L
private const val PAIR: Int = 2
private const val HALF_BITS: Int = 32
private const val LOW_BITS: Long = 0xFFFF_FFFFL
private const val TURNS: Int = 4
private const val DRAWS: Int = 32
private const val CALLS: Int = 3

private val ejection: Duration = 10.seconds

private const val NEAR: String = "zone-a"
private const val FAR: String = "zone-b"
private const val ZONED_CALLS: Int = 24
private const val HEAVY: Int = 3
private const val WEIGHED_DRAWS: Int = 400
private const val CELL_A: String = "cell-a"
private const val CELL_B: String = "cell-b"
private const val CELL_C: String = "cell-c"
private const val REGION_A: String = "eu"
private const val REGION_B: String = "us"

private val nearA: Endpoint = Endpoint.Mesh(host = "10.0.1.1", port = Port(PORT), zone = NEAR)
private val nearB: Endpoint = Endpoint.Mesh(host = "10.0.1.2", port = Port(PORT), zone = NEAR)
private val farA: Endpoint = Endpoint.Mesh(host = "10.0.2.1", port = Port(PORT), zone = FAR)
private val farB: Endpoint = Endpoint.Mesh(host = "10.0.2.2", port = Port(PORT), zone = FAR)

private val nearby: Place = Place(zone = NEAR, cell = null, region = null)

private val nowhere: Place = Place(zone = null, cell = null, region = null)

private val first: Endpoint = Endpoint.Mesh("10.0.0.7", Port(PORT))
private val second: Endpoint = Endpoint.Mesh("10.0.0.8", Port(PORT))
private val local: Endpoint = Endpoint.Ipc(IpcAddress.Named(IpcName("payments")))

private fun counting(): Entropy {
    var next = 0L
    return Entropy { next++ * Long.MAX_VALUE / STEP_DIVISOR }
}

private fun balancerOf(
    balancing: Balancing = Balancing.RoundRobin,
    isIpcPreferred: Boolean = true,
    entropy: Entropy = SecureEntropy,
    timeSource: TestTimeSource = TestTimeSource(),
    locality: Locality = LocalityBuilder().build(),
): Balancer = Balancer(
    balancing = balancing,
    isIpcPreferred = isIpcPreferred,
    entropy = entropy,
    timeSource = timeSource,
    locality = locality,
)

private fun Balancer.at(endpoints: List<Endpoint>, place: Place): Endpoint? =
    choose(endpoints = endpoints, isMeshOnly = false, isMeshReachable = true, place = place)?.endpoint

private fun Balancer.after(endpoints: List<Endpoint>, tried: Set<Endpoint>, place: Place = nowhere): Endpoint? = choose(
    endpoints = endpoints,
    isMeshOnly = false,
    isMeshReachable = true,
    place = place,
    tried = tried,
)?.endpoint

private fun Balancer.next(endpoints: List<Endpoint>): Endpoint? =
    choose(endpoints, isMeshOnly = false, isMeshReachable = true)?.endpoint

class BalancerTest : FunSpec({
    context("the choice for a call that was tried before") {
        test("leaves out the endpoints it tried, whatever is drawn, and starts over once it tried all") {
            Balancing.entries.forEach { balancing ->
                val balancer = balancerOf(balancing)
                repeat(DRAWS) {
                    balancer.after(listOf(first, second), tried = setOf(first)) shouldBe second
                    balancer.after(listOf(first), tried = setOf(first)) shouldBe first
                }
            }
        }

        test("leaves the zone of the caller once every endpoint in it was tried") {
            val balancer = balancerOf()
            val tried = setOf(nearA, nearB)
            repeat(DRAWS) {
                balancer.after(listOf(nearA, nearB, farA), tried = tried, place = nearby) shouldBe farA
            }
        }

        test("leaves the host once every endpoint on it was tried") {
            val balancer = balancerOf()
            balancer.after(listOf(local, first), tried = emptySet()) shouldBe local
            balancer.after(listOf(local, first), tried = setOf(local)) shouldBe first
            balancer.after(listOf(local, first), tried = setOf(local, first)) shouldBe local
        }

        test("takes an ejected endpoint it did not try while most endpoints are ejected") {
            val balancer = balancerOf()
            val trio = listOf(first, second, farA)
            listOf(first, second).forEach { endpoint ->
                val state = balancer.choose(
                    endpoints = trio,
                    isMeshOnly = false,
                    isMeshReachable = true,
                    tried = trio.toSet() - endpoint,
                )
                checkNotNull(state).failed(limit = 1, ejection = ejection)
            }
            balancer.after(trio, tried = setOf(first, farA)) shouldBe second
        }
    }

    context("the choice of an endpoint") {
        test("prefers IPC on the same host unless told otherwise") {
            balancerOf().next(listOf(first, local, second)) shouldBe local
            balancerOf(isIpcPreferred = false).next(listOf(local, first)) shouldBe local
            balancerOf(isIpcPreferred = false).next(listOf(first, local)) shouldBe first
        }

        test("takes only the mesh for streams and upgrades") {
            val balancer = balancerOf()
            balancer.choose(listOf(local, first), isMeshOnly = true, isMeshReachable = true)?.endpoint shouldBe first
            balancer.choose(listOf(local), isMeshOnly = true, isMeshReachable = true) shouldBe null
        }

        test("leaves out the mesh when no TLS context reaches it") {
            val balancer = balancerOf(isIpcPreferred = false)
            balancer.choose(listOf(first, local), isMeshOnly = false, isMeshReachable = false)?.endpoint shouldBe local
            balancer.choose(listOf(first), isMeshOnly = false, isMeshReachable = false) shouldBe null
        }

        test("finds nothing without endpoints") {
            balancerOf().next(emptyList()) shouldBe null
        }

        test("forgets an endpoint that is gone") {
            val balancer = balancerOf()
            val state = checkNotNull(balancer.choose(listOf(first), isMeshOnly = false, isMeshReachable = true))
            state.failed(limit = 1, ejection = ejection)
            balancer.next(listOf(second))
            val returned = checkNotNull(balancer.choose(listOf(first), isMeshOnly = false, isMeshReachable = true))
            returned.isEjected shouldBe false
        }
    }

    context("the round robin") {
        test("takes the endpoints in turn") {
            val balancer = balancerOf()
            val endpoints = listOf(first, second)
            List(TURNS) { balancer.next(endpoints) } shouldBe listOf(first, second, first, second)
        }
    }

    context("the power of two choices") {
        test("takes the less loaded of two drawn endpoints") {
            val balancer = balancerOf(balancing = Balancing.PowerOfTwo, entropy = counting())
            val twin = counting()
            val endpoints = listOf(first, second)
            val loaded = checkNotNull(balancer.choose(endpoints, isMeshOnly = false, isMeshReachable = true))
            twin.nextLong()
            loaded.enter()
            repeat(DRAWS) {
                val bits = twin.nextLong()
                val drawn = listOf(
                    endpoints[((bits ushr HALF_BITS) % PAIR).toInt()],
                    endpoints[((bits and LOW_BITS) % PAIR).toInt()],
                )
                val expected = drawn.firstOrNull { endpoint -> endpoint != loaded.endpoint } ?: drawn.first()
                balancer.next(endpoints) shouldBe expected
            }
            loaded.leave()
            loaded.inFlight shouldBe 0
        }
    }

    context("the ejection") {
        test("leaves out an endpoint after its failures in a row until the ejection passed") {
            val time = TestTimeSource()
            val balancer = balancerOf(timeSource = time)
            val endpoints = listOf(first, second)
            val state = checkNotNull(balancer.choose(listOf(first), isMeshOnly = false, isMeshReachable = true))
            state.failed(limit = FAILURES, ejection = ejection)
            state.isEjected shouldBe false
            state.failed(limit = FAILURES, ejection = ejection)
            state.isEjected shouldBe true
            List(CALLS) { balancer.next(endpoints) } shouldBe listOf(second, second, second)
            time += ejection
            state.isEjected shouldBe false
        }

        test("never leaves out the last endpoint and forgets failures after a success") {
            val balancer = balancerOf()
            val state = checkNotNull(balancer.choose(listOf(first), isMeshOnly = false, isMeshReachable = true))
            state.failed(limit = 1, ejection = ejection)
            state.isEjected shouldBe true
            balancer.next(listOf(first)) shouldBe first
            state.succeeded()
            state.isEjected shouldBe false
            state.failed(limit = FAILURES, ejection = ejection)
            state.succeeded()
            state.failed(limit = FAILURES, ejection = ejection)
            state.isEjected shouldBe false
        }
    }
    context("the zones of the endpoints") {
        test("keep calls in the zone of the caller while it has enough healthy instances") {
            val balancer = balancerOf()
            val zoned = listOf(nearA, nearB, farA, farB)
            val chosen = List(
                ZONED_CALLS,
            ) { balancer.choose(endpoints = zoned, isMeshOnly = false, isMeshReachable = true, place = nearby) }
            chosen.all { state -> (state?.endpoint as? Endpoint.Mesh)?.zone == NEAR } shouldBe true
        }

        test("spill over to other zones as the instances of the zone fail, and spread all when too few remain") {
            val time = TestTimeSource()
            val balancer = balancerOf(timeSource = time)
            val zoned = listOf(nearA, nearB, farA, farB)
            val nearState = checkNotNull(balancer.choose(listOf(nearA), isMeshOnly = false, isMeshReachable = true))
            nearState.failed(limit = 1, ejection = ejection)
            val chosen = List(ZONED_CALLS) {
                balancer.choose(endpoints = zoned, isMeshOnly = false, isMeshReachable = true, place = nearby)?.endpoint
            }
            chosen.toSet() shouldBe setOf(nearB, farA, farB)
            val single = listOf(nearA, farA, farB)
            val spread = List(ZONED_CALLS) {
                balancer.at(single, nearby)
            }
            spread.toSet() shouldBe setOf(farA, farB)
            val unzoned = List(
                ZONED_CALLS,
            ) { balancer.choose(zoned, isMeshOnly = false, isMeshReachable = true)?.endpoint }
            (unzoned.toSet().size > 2) shouldBe true
        }

        test("use every endpoint, ejected ones too, once fewer than half of them are healthy") {
            val balancer = balancerOf()
            val trio = listOf(farA, farB, nearA)
            repeat(times = 2) {
                val state = checkNotNull(balancer.choose(trio, isMeshOnly = false, isMeshReachable = true))
                state.failed(limit = 1, ejection = ejection)
            }
            val chosen = List(
                ZONED_CALLS,
            ) { balancer.choose(trio, isMeshOnly = false, isMeshReachable = true)?.endpoint }
            chosen.toSet() shouldBe trio.toSet()
        }
    }

    context("the cells and regions of the endpoints") {
        test("keep calls in the own cell and region and reach other regions only when allowed") {
            val placed = Place(zone = null, cell = CELL_A, region = REGION_A)
            val own = Endpoint.Mesh(host = "10.0.3.1", port = Port(PORT), cell = CELL_A, region = REGION_A)
            val sibling = Endpoint.Mesh(host = "10.0.3.2", port = Port(PORT), cell = CELL_B, region = REGION_A)
            val abroad = Endpoint.Mesh(host = "10.0.3.3", port = Port(PORT), cell = CELL_C, region = REGION_B)
            val balancer = balancerOf()
            val chosen = List(ZONED_CALLS) {
                balancer.at(listOf(own, sibling, abroad), placed)
            }
            chosen.toSet() shouldBe setOf(own)
            balancer.at(listOf(abroad), placed) shouldBe null
            val crossing = LocalityBuilder()
            crossing.isCrossRegion = true
            val open = balancerOf(locality = crossing.build())
            open.at(listOf(abroad), placed) shouldBe abroad
            val unrouted = LocalityBuilder()
            unrouted.mode = LocalityMode.Off
            val spread = balancerOf(locality = unrouted.build())
            val anywhere = List(ZONED_CALLS) {
                spread.at(listOf(own, abroad), placed)
            }
            anywhere.toSet() shouldBe setOf(own, abroad)
        }
    }

    context("the weights of the endpoints") {
        test("give a heavier endpoint its share of the calls in turn and when drawn by two") {
            val heavy = Endpoint.Mesh(host = "10.0.4.1", port = Port(PORT), weight = HEAVY)
            val light = Endpoint.Mesh(host = "10.0.4.2", port = Port(PORT))
            val turns = balancerOf()
            val inTurn = List(HEAVY + 1) { turns.next(listOf(heavy, light)) }
            inTurn.count { endpoint -> endpoint == heavy } shouldBe HEAVY
            val drawn = balancerOf(balancing = Balancing.PowerOfTwo)
            val picked = List(WEIGHED_DRAWS) { drawn.next(listOf(heavy, light)) }
            (picked.count { endpoint -> endpoint == heavy } > WEIGHED_DRAWS / 2) shouldBe true
        }
    }

    context("the routes of the balancer") {
        test("are kept for an equal list of endpoints and built again when the mesh cannot be reached") {
            val balancer = balancerOf()
            val endpoints = listOf(first, local)
            balancer.next(endpoints) shouldBe local
            balancer.next(endpoints.toList()) shouldBe local
            val unreachable = balancer.choose(endpoints, isMeshOnly = false, isMeshReachable = false)
            unreachable?.endpoint shouldBe local
            val elsewhere = balancer.at(endpoints, nearby)
            elsewhere shouldBe local
            balancer.choose(listOf(first), isMeshOnly = false, isMeshReachable = false) shouldBe null
            balancer.choose(listOf(first), isMeshOnly = true, isMeshReachable = true)?.endpoint shouldBe first
        }
    }

    context("the picks of the balancer") {
        test("are counted by the tier they took, in a panic and when locality is off") {
            val meters = meterRegistry()
            val picks = Picks.of(family = Picks.family(meters), service = "payments")
            val zoned = Balancer(
                balancing = Balancing.RoundRobin,
                isIpcPreferred = true,
                entropy = SecureEntropy,
                timeSource = TestTimeSource(),
                picks = picks,
            )
            zoned.at(listOf(nearA, nearB, farA, farB), nearby) shouldBe nearA
            val trio = listOf(farA, farB, nearA)
            repeat(times = 2) {
                val state = checkNotNull(zoned.choose(trio, isMeshOnly = false, isMeshReachable = true))
                state.failed(limit = 1, ejection = ejection)
            }
            zoned.choose(trio, isMeshOnly = false, isMeshReachable = true).shouldNotBeNull()
            val unrouted = LocalityBuilder()
            unrouted.mode = LocalityMode.Off
            val off = Balancer(
                balancing = Balancing.RoundRobin,
                isIpcPreferred = true,
                entropy = SecureEntropy,
                timeSource = TestTimeSource(),
                locality = unrouted.build(),
                picks = picks,
            )
            off.next(listOf(first)) shouldBe first
            off.next(emptyList()) shouldBe null
            val families = meters.snapshot().families
            val family = families.single { found -> found.descriptor.name.value == "kortex.client.picks" }
            val counted = family.points.associate { point ->
                point.labels.values.last() to (point as SumPoint).value
            }
            counted.filterValues { value -> value > 0.0 }.keys shouldBe setOf("zone", "cell", "panic", "any")
        }
    }
})
