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

package com.davils.kortex.network.server

import com.davils.kheck.core.sink.custom.sink
import com.davils.kollect.core.trace.SpanOutcome
import com.davils.konnect.core.port.Port
import com.davils.kore.core.failure.attempted
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.network.server.fixture.BREAKING_PATH
import com.davils.kortex.network.server.fixture.DETAIL
import com.davils.kortex.network.server.fixture.FAILING_PATH
import com.davils.kortex.network.server.fixture.LOOPBACK
import com.davils.kortex.network.server.fixture.MISSING_PATH
import com.davils.kortex.network.server.fixture.MemorySink
import com.davils.kortex.network.server.fixture.MemoryTracer
import com.davils.kortex.network.server.fixture.RAW_PATH
import com.davils.kortex.network.server.fixture.failing
import com.davils.kortex.network.server.fixture.plainClient
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlin.time.Duration.Companion.seconds

private const val CALLS: Int = 5
private const val OPERATION_FAILED: String = "A handler of the server failed unexpectedly"
private const val ROUTE_FAILED: String = "A route of the server failed unexpectedly"
private val patience = 5.seconds

private suspend fun withFailing(sink: MemorySink, tracing: MemoryTracer, block: suspend HttpClient.(String) -> Unit) {
    withTestService(configure = {
        telemetry { tracer = tracing }
        kaddon {
            install(Logging) { kheck { sink("memory", sink) } }
            install(Server) {
                http {
                    host = LOOPBACK
                    port = Port(0)
                    isTlsDisabled = true
                }
            }
            install(failing())
        }
    }) { tested ->
        val port = checkNotNull(checkNotNull(tested.addon(Server)).httpPort)
        plainClient().use { client -> client.block("http://$LOOPBACK:$port") }
    }
}

private suspend fun MemorySink.lineOf(message: String): String = eventually(patience) {
    val lines = records.filter { record -> message in record }
    lines shouldHaveSize 1
    lines.single()
}

class FailureIntegrationTest : FunSpec({
    context("a handler that throws") {
        test("is logged once with its operation and its type, never with its text, and fails its span") {
            val sink = MemorySink()
            val tracer = MemoryTracer()
            withFailing(sink, tracer) { url ->
                repeat(CALLS) { get(url + FAILING_PATH).status shouldBe HttpStatusCode.InternalServerError }
                val line = sink.lineOf(OPERATION_FAILED)
                line shouldContain "failing"
                line shouldContain "IllegalStateException"
                line shouldNotContain DETAIL
                tracer.outcomes shouldContain ("kapi.server.request" to SpanOutcome.Error)
            }
        }
    }

    context("a route of Ktor that throws") {
        test("answers with a problem and is logged, both without the text of the exception") {
            val sink = MemorySink()
            withFailing(sink, MemoryTracer()) { url ->
                val response = get(url + RAW_PATH)
                response.status shouldBe HttpStatusCode.InternalServerError
                response.bodyAsText() shouldContain "kortex.server.internal"
                response.bodyAsText() shouldNotContain DETAIL
                val line = sink.lineOf(ROUTE_FAILED)
                line shouldContain "IOException"
                line shouldNotContain DETAIL
            }
        }

        test("keeps the status of an exception of Ktor without its text and logs nothing") {
            val sink = MemorySink()
            withFailing(sink, MemoryTracer()) { url ->
                val response = get(url + MISSING_PATH)
                response.status shouldBe HttpStatusCode.NotFound
                response.bodyAsText() shouldBe ""
                get(url + RAW_PATH).status shouldBe HttpStatusCode.InternalServerError
                sink.lineOf(ROUTE_FAILED) shouldNotContain "NotFoundException"
            }
        }

        test("is logged by its type when it already began its answer") {
            val sink = MemorySink()
            withFailing(sink, MemoryTracer()) { url ->
                val answer = attempted { get(url + BREAKING_PATH).bodyAsText() }
                answer.getOrNull().orEmpty() shouldNotContain DETAIL
                val line = sink.lineOf(ROUTE_FAILED)
                line shouldContain "IllegalStateException"
                line shouldNotContain DETAIL
            }
        }
    }
})
