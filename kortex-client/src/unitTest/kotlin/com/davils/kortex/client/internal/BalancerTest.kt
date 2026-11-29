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

package com.davils.kortex.client.internal

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kore.core.random.Entropy
import com.davils.kore.core.random.SecureEntropy
import com.davils.kortex.client.Balancing
import com.davils.kortex.client.Endpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val FAILURES: Int = 2
private const val PORT: Int = 9443
private const val STEP_DIVISOR: Long = 7L
private const val PAIR: Int = 2
private const val TURNS: Int = 4
private const val DRAWS: Int = 32
private const val CALLS: Int = 3

private val ejection: Duration = 10.seconds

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
): Balancer = Balancer(
    balancing = balancing,
    isIpcPreferred = isIpcPreferred,
    entropy = entropy,
    timeSource = timeSource,
)

private fun Balancer.next(endpoints: List<Endpoint>): Endpoint? =
    choose(endpoints, isMeshOnly = false, isMeshReachable = true)?.endpoint

class BalancerTest : FunSpec({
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
            twin.nextInt(PAIR)
            twin.nextInt(PAIR)
            loaded.enter()
            repeat(DRAWS) {
                val drawn = listOf(endpoints[twin.nextInt(PAIR)], endpoints[twin.nextInt(PAIR)])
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
})
