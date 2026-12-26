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

package com.davils.kortex.network.server.internal.listener

import com.davils.kortex.core.trace.TraceContext
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.http.Headers

class TraceHeadersTest : FunSpec({
    context("the trace of a request") {
        test("keeps the state of every header line") {
            val headers = Headers.build {
                append(name = TraceContext.TRACEPARENT, value = TraceContext.root().traceparent)
                val states = listOf("foo=1", "bar=2", "baz=3")
                states.forEach { state -> append(name = TraceContext.TRACESTATE, value = state) }
            }
            traceOf(headers)?.state shouldBe "foo=1,bar=2,baz=3"
        }
    }
})
