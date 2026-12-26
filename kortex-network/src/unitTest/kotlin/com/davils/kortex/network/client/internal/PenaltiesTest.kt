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

import com.davils.konnect.core.port.Port
import com.davils.kortex.core.Rejection
import com.davils.kortex.network.client.Endpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val MESH_PORT: Int = 9443

private val orders: Endpoint = Endpoint.Mesh("orders.internal", Port(MESH_PORT))
private val overloaded: Pair<String, List<String>> = Rejection.HEADER to listOf(Rejection.Overload.token)

class PenaltiesTest : FunSpec({
    context("the penalty of an endpoint") {
        test("is the wait an instance asked for that is overloaded or drains, at least a second and at most a minute") {
            penaltyOf(headersOf(overloaded)) shouldBe 1.seconds
            penaltyOf(headersOf(overloaded, HttpHeaders.RetryAfter to listOf("3"))) shouldBe 3.seconds
            penaltyOf(headersOf(overloaded, HttpHeaders.RetryAfter to listOf("0"))) shouldBe 1.seconds
            penaltyOf(headersOf(overloaded, HttpHeaders.RetryAfter to listOf("3600"))) shouldBe 60.seconds
            penaltyOf(headersOf(overloaded, HttpHeaders.RetryAfter to listOf("soon"))) shouldBe 1.seconds
            val draining = Rejection.HEADER to listOf(Rejection.Drain.token)
            penaltyOf(headersOf(draining, HttpHeaders.RetryAfter to listOf("2"))) shouldBe 2.seconds
        }

        test("is none for an answer that names another reason or none") {
            penaltyOf(headersOf(name = Rejection.HEADER, value = Rejection.Deadline.token)).shouldBeNull()
            penaltyOf(headersOf()).shouldBeNull()
        }

        test("leaves the endpoint out for its length without counting a failure") {
            val time = TestTimeSource()
            val state = EndpointState(orders, time)
            state.penalized(2.seconds)
            state.isEjected shouldBe true
            time += 3.seconds
            state.isEjected shouldBe false
        }
    }

    context("the pause an instance asked for") {
        test("ends only with time, not with the answer to a call it took before or a shorter pause") {
            val time = TestTimeSource()
            val state = EndpointState(orders, time)
            state.penalized(3.seconds)
            state.succeeded()
            state.penalized(1.seconds)
            time += 2.seconds
            state.isEjected shouldBe true
            time += 1.seconds
            state.isEjected shouldBe false
        }

        test("grows when the instance asks for a longer one meanwhile") {
            val time = TestTimeSource()
            val state = EndpointState(orders, time)
            state.penalized(1.seconds)
            state.penalized(3.seconds)
            time += 2.seconds
            state.isEjected shouldBe true
            time += 1.seconds
            state.isEjected shouldBe false
        }
    }

    context("an endpoint that fails again after it was left out") {
        test("is left out at once, and only after a success takes the failures in a row again") {
            val time = TestTimeSource()
            val state = EndpointState(orders, time)
            repeat(2) { state.failed(limit = 3, ejection = 10.seconds) }
            state.isEjected shouldBe false
            state.failed(limit = 3, ejection = 10.seconds)
            state.isEjected shouldBe true
            time += 11.seconds
            state.isEjected shouldBe false
            state.failed(limit = 3, ejection = 10.seconds)
            state.isEjected shouldBe true
            state.succeeded()
            state.failed(limit = 3, ejection = 10.seconds)
            state.isEjected shouldBe false
        }
    }
})
