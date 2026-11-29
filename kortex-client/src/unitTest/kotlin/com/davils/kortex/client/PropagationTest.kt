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

package com.davils.kortex.client

import com.davils.kapi.runtime.client.call.Call
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.kapi.runtime.client.pipeline.CallPhase
import com.davils.kapi.runtime.core.response.Headers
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
import kotlin.time.Duration.Companion.seconds

private const val PAYMENTS: String = "payments"
private const val OK: Int = 200
private const val STATE: String = "vendor=value"

private val BUDGET: Duration = 30.seconds

private suspend fun headersSent(context: CoroutineContext): Map<String, String> =
    withTestService(configure = { install(Clients) { discovery = Discovery { emptyList() } } }) { tested ->
        val clients = checkNotNull(tested.plugin(Clients))
        val sent = mutableListOf<Call>()
        val client = clients.api(PAYMENTS) {
            intercept(CallPhase.Send, "answer") { trip ->
                sent += trip.call
                trip.withExchange(Exchange.Answered(status = OK, headers = Headers.Empty, content = ByteString()))
            }
        }
        withContext(context) { client.execute(apiCall(operation = "echo", method = "GET") { path("/echo") }) }
        sent.single().headers.associate { entry -> entry.name to entry.value }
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
        }
    }
})
