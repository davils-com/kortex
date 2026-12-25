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

package com.davils.kortex.network.client

import com.davils.kapi.runtime.client.call.Call
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.kapi.runtime.client.pipeline.CallPhase
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kore.core.concurrency.Criticality
import com.davils.kortex.core.criticality.CallCriticality
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.core.trace.TraceContext
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.withContext
import kotlinx.io.bytestring.ByteString
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val PAYMENTS: String = "payments"
private const val OK: Int = 200
private const val STATE: String = "vendor=value"

private val BUDGET: Duration = 30.seconds
private val SHORT: Duration = 1.seconds

private suspend fun callsSent(
    context: CoroutineContext,
    limit: Duration? = null,
    clientLimit: Duration? = null,
): List<Call> =
    withTestService(configure = { kaddon { install(Clients) { discovery = Discovery { emptyList() } } } }) { tested ->
        val clients = checkNotNull(tested.addon(Clients))
        val sent = mutableListOf<Call>()
        val client = clients.api(PAYMENTS) {
            isDefaultResilience = false
            clientLimit?.let { found -> timeout = Timeout(request = found) }
            intercept(CallPhase.Send, "answer") { trip ->
                val answered = Exchange.Answered(status = OK, headers = Headers.Empty, content = ByteString())
                if (trip.exchange == null) sent += trip.call
                trip.withExchange(trip.exchange ?: answered)
            }
        }
        val call = apiCall(operation = "echo", method = "GET") {
            path("/echo")
            limit?.let { found -> timeout(request = found) }
        }
        withContext(context) { client.execute(call) }
        sent.toList()
    }

private suspend fun headersSent(context: CoroutineContext): Map<String, String> {
    val sent = callsSent(context).single()
    return sent.headers.associate { entry -> entry.name to entry.value }
}

class PropagationTest : FunSpec({
    context("a call of kapi") {
        test("sends nothing along outside a trace and without a deadline") {
            headersSent(EmptyCoroutineContext).keys.filter { name -> name.startsWith("trace") } shouldBe emptyList()
        }

        test("sends a child of the trace with its state") {
            val root = TraceContext.root()
            val trace = checkNotNull(TraceContext.parse(traceparent = root.traceparent, tracestate = STATE))
            val headers = headersSent(trace)
            val parent = checkNotNull(headers[TraceContext.TRACEPARENT])
            checkNotNull(TraceContext.parse(parent)).traceId shouldBe trace.traceId
            parent shouldNotBe trace.traceparent
            headers[TraceContext.TRACESTATE] shouldBe STATE
            headers[CallDeadline.HEADER] shouldBe null
        }

        test("sends the deadline alone") {
            val headers = headersSent(CallDeadline.after(BUDGET))
            headers[TraceContext.TRACEPARENT] shouldBe null
            val remaining = checkNotNull(headers[CallDeadline.HEADER]).toLong()
            (remaining in 1L..BUDGET.inWholeMilliseconds) shouldBe true
            headers[CallCriticality.HEADER] shouldBe null
        }

        test("sends the criticality of the call") {
            val headers = headersSent(CallCriticality(Criticality.Sheddable))
            headers[CallCriticality.HEADER] shouldBe "sheddable"
        }

        test("allows a request no more time than its deadline leaves, and keeps a shorter timeout of its own") {
            val bounded = callsSent(CallDeadline.after(BUDGET)).single()
            val timeout = checkNotNull(bounded.timeout)
            val request = checkNotNull(timeout.request)
            (request <= BUDGET) shouldBe true
            val own = callsSent(CallDeadline.after(BUDGET), limit = SHORT).single()
            own.timeout?.request shouldBe SHORT
        }

        test("allows a request no more time than its client under a longer deadline") {
            val long = CallDeadline.after(1.hours)
            val configured = callsSent(long, clientLimit = SHORT).single()
            configured.timeout?.request shouldBe SHORT
            val default = callsSent(long).single()
            default.timeout?.request shouldBe 1.minutes
            val longer = callsSent(long, limit = BUDGET, clientLimit = SHORT).single()
            longer.timeout?.request shouldBe BUDGET
        }

        test("never sends a call whose deadline has passed") {
            callsSent(CallDeadline.after(Duration.ZERO)) shouldBe emptyList()
        }
    }
})
