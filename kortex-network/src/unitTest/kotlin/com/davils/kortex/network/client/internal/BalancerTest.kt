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
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.kotest.matchers.types.shouldNotBeSameInstanceAs
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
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
private val retention: Duration = 10.minutes

private const val NEAR: String = "zone-a"
private const val FAR: String = "zone-b"
private const val ZONED_CALLS: Int = 24
private const val LAST_OF_TWO: Long = 0x1_0000_0001L
private const val HEAVY: Int = 3
private const val WEIGHED_DRAWS: Int = 400
private const val CELL_A: String = "cell-a"
private const val CELL_B: String = "cell-b"
private const val CELL_C: String = "cell-c"
private const val REGION_A: String = "eu"
private const val OWN_HOST: String = "10.0.3.1"
private const val PAYMENTS: String = "payments"
private const val REGION_B: String = "us"

private val nearA: Endpoint = Endpoint.Mesh(host = "10.0.1.1", port = Port(PORT), zone = NEAR)
private val nearB: Endpoint = Endpoint.Mesh(host = "10.0.1.2", port = Port(PORT), zone = NEAR)
private val farA: Endpoint = Endpoint.Mesh(host = "10.0.2.1", port = Port(PORT), zone = FAR)
private val farB: Endpoint = Endpoint.Mesh(host = "10.0.2.2", port = Port(PORT), zone = FAR)

private val nearby: Place = Place(zone = NEAR, cell = null, region = null)

private val nowhere: Place = Place(zone = null, cell = null, region = null)

private val first: Endpoint = Endpoint.Mesh("10.0.0.7", Port(PORT))
private val second: Endpoint = Endpoint.Mesh("10.0.0.8", Port(PORT))
private val local: Endpoint = Endpoint.Ipc(IpcAddress.Named(IpcName(PAYMENTS)))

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

private fun Balancer.stateOf(endpoint: Endpoint): EndpointState? =
    choose(listOf(endpoint), isMeshOnly = false, isMeshReachable = true)

@OptIn(ExperimentalAtomicApi::class)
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

    context("the room at other endpoints") {
        test("is left while an endpoint the call did not try is healthy, over the mesh too") {
            val route = balancerOf().routeOf(
                endpoints = listOf(local, first),
                isMeshOnly = false,
                isMeshReachable = true,
                place = nowhere,
            )
            route.hasHealthyBesides(setOf(local)) shouldBe true
            route.hasHealthyBesides(setOf(local, first)) shouldBe false
            route.reserve.single().failed(limit = 1, ejection = ejection)
            route.hasHealthyBesides(setOf(local)) shouldBe false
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

        test("forgets an endpoint that is gone once it was not used for a while, but none with a call in flight") {
            val time = TestTimeSource()
            val balancer = balancerOf(timeSource = time)
            val idle = checkNotNull(balancer.stateOf(first))
            val busy = checkNotNull(balancer.stateOf(second))
            busy.enter()
            time += retention - 1.seconds
            balancer.next(listOf(farA))
            balancer.stateOf(first) shouldBeSameInstanceAs idle
            time += 1.seconds
            balancer.next(listOf(farA))
            balancer.stateOf(first) shouldNotBeSameInstanceAs idle
            balancer.stateOf(second) shouldBeSameInstanceAs busy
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

        test("lasts while the calls switch between the versions of a rollout") {
            val balancer = balancerOf()
            val stable = listOf(first, second)
            val state = checkNotNull(balancer.stateOf(first))
            state.enter()
            repeat(FAILURES) {
                state.failed(limit = FAILURES, ejection = ejection)
                balancer.next(listOf(farA)) shouldBe farA
            }
            List(CALLS) {
                balancer.next(listOf(farA))
                balancer.next(stable)
            } shouldBe listOf(second, second, second)
            balancer.stateOf(first)?.inFlight shouldBe 1
        }

        test("moves every call from an ejected endpoint on the same host to the mesh until it passed") {
            val time = TestTimeSource()
            val balancer = balancerOf(timeSource = time)
            val endpoints = listOf(local, first, second)
            checkNotNull(balancer.stateOf(local)).failed(limit = 1, ejection = ejection)
            List(CALLS) { balancer.next(endpoints) } shouldNotContain local
            balancer.next(listOf(local, first)) shouldBe first
            balancer.after(listOf(local, first), tried = setOf(local, first)) shouldBe first
            time += ejection
            balancer.next(endpoints) shouldBe local
        }

        test("moves every call from a paused endpoint on the same host to the mesh") {
            val balancer = balancerOf()
            checkNotNull(balancer.stateOf(local)).penalized(ejection)
            List(CALLS) { balancer.next(listOf(local, first, second)) } shouldNotContain local
        }

        test("spreads the calls over the host and the mesh once fewer than half of all endpoints are healthy") {
            val balancer = balancerOf()
            val endpoints = listOf(local, first, second)
            listOf(local, first).forEach { endpoint ->
                checkNotNull(balancer.stateOf(endpoint)).failed(limit = 1, ejection = ejection)
            }
            List(CALLS) { balancer.next(endpoints) }.toSet() shouldBe endpoints.toSet()
        }

        test("keeps the calls on a healthy endpoint on the same host while the mesh fails") {
            val balancer = balancerOf()
            listOf(first, second).forEach { endpoint ->
                checkNotNull(balancer.stateOf(endpoint)).failed(limit = 1, ejection = ejection)
            }
            List(CALLS) { balancer.next(listOf(local, first, second)) }.toSet() shouldBe setOf(local)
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
            val own = Endpoint.Mesh(host = OWN_HOST, port = Port(PORT), cell = CELL_A, region = REGION_A)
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

    context("the endpoints that stopped reporting") {
        val place = Place(zone = null, cell = CELL_A, region = REGION_A)

        fun endpointOf(host: String, cell: String, region: String, isStale: Boolean): Endpoint =
            Endpoint.Mesh(host = host, port = Port(PORT), cell = cell, region = region, isStale = isStale)

        val lost = endpointOf(host = OWN_HOST, cell = CELL_A, region = REGION_A, isStale = true)
        val near = endpointOf(host = "10.0.3.2", cell = CELL_B, region = REGION_A, isStale = false)
        val far = endpointOf(host = "10.0.3.3", cell = CELL_C, region = REGION_B, isStale = false)

        test("give way to another cell of the region and stay in use while only another region has better ones") {
            balancerOf().at(listOf(lost, near), place) shouldBe near
            balancerOf().at(listOf(lost, far), place) shouldBe lost
            balancerOf().at(listOf(lost), place) shouldBe lost
            balancerOf().after(listOf(lost, near), tried = setOf(near), place = place) shouldBe lost
            val stale = Endpoint.Ipc(address = IpcAddress.Named(IpcName(PAYMENTS)), isStale = true)
            balancerOf().at(listOf(stale, near), place) shouldBe near
        }

        test("are used again as soon as they report") {
            val balancer = balancerOf()
            val back = endpointOf(host = OWN_HOST, cell = CELL_A, region = REGION_A, isStale = false)
            balancer.at(listOf(lost, near), place) shouldBe near
            balancer.at(listOf(back, near), place) shouldBe back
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

    context("an endpoint that is offered with other values") {
        test("takes its new share of the calls and keeps its failures") {
            val balancer = balancerOf()
            val light = Endpoint.Mesh(host = "10.0.5.1", port = Port(PORT))
            val raised = Endpoint.Mesh(host = "10.0.5.1", port = Port(PORT), weight = HEAVY)
            balancer.next(listOf(first, light))
            checkNotNull(balancer.stateOf(light)).failed(limit = FAILURES, ejection = ejection)
            val inTurn = List(HEAVY + 1) { balancer.next(listOf(first, raised)) }
            inTurn.count { endpoint -> endpoint == raised } shouldBe HEAVY
            val state = checkNotNull(balancer.stateOf(raised))
            state.failed(limit = FAILURES, ejection = ejection)
            state.isEjected shouldBe true
        }

        test("is preferred in its new zone") {
            val balancer = balancerOf()
            val moved = Endpoint.Mesh(host = "10.0.5.2", port = Port(PORT), zone = FAR)
            val arrived = Endpoint.Mesh(host = "10.0.5.2", port = Port(PORT), zone = NEAR)
            List(ZONED_CALLS) { balancer.at(listOf(nearA, moved), nearby) }.toSet().size shouldBe 2
            balancer.at(listOf(nearA, arrived, farA), nearby)
            val chosen = List(ZONED_CALLS) { balancer.at(listOf(nearA, arrived, farA), nearby) }
            chosen.toSet() shouldBe setOf(nearA, arrived)
        }
    }

    context("an endpoint that is ejected while another call chooses") {
        test("does not leave that call without an endpoint") {
            val ejected = AtomicReference<EndpointState?>(null)
            val balancer = balancerOf(
                balancing = Balancing.PowerOfTwo,
                entropy = Entropy {
                    ejected.load()?.failed(limit = 1, ejection = ejection)
                    LAST_OF_TWO
                },
            )
            ejected.store(balancer.stateOf(first))
            balancer.next(listOf(first, second)) shouldBe second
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
            val picks = Picks.of(family = Picks.family(meters), service = PAYMENTS)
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
