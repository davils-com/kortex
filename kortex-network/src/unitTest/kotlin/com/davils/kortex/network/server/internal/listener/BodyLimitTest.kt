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

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.request.receive
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val PATH: String = "/upload"

private val stalled: OutgoingContent = object : OutgoingContent.ReadChannelContent() {
    override fun readFrom(): ByteReadChannel = ByteChannel()
}

@OptIn(ExperimentalCoroutinesApi::class)
class BodyLimitTest : FunSpec({
    context("the limit of the body of a call") {
        test("ends the call whose body stopped, also when its time was up as soon as it was read") {
            listOf(Duration.ZERO, 10.seconds).forEach { timeout ->
                runTest {
                    val limit = BodyLimit(timeout, testScheduler.timeSource)
                    limit.met { limit.limited(ByteChannel()).awaitContent() } shouldBe false
                    testScheduler.currentTime shouldBe timeout.inWholeMilliseconds
                }
            }
        }

        test("is met by a call that ends in time, and hands on what the call failed with") {
            runTest {
                val limit = BodyLimit(10.seconds, testScheduler.timeSource)
                limit.met { limit.limited(ByteReadChannel("body")).awaitContent() } shouldBe true
                shouldThrow<IllegalStateException> { limit.met { error("failed") } }.message shouldBe "failed"
            }
        }
    }

    context("a listener on an engine other than Netty") {
        test("answers a call whose body stopped with 408 on a connection that closes").config(timeout = 20.seconds) {
            testApplication {
                application {
                    follow()
                    limitBody(50.milliseconds, TimeSource.Monotonic)
                    routing { post(PATH) { call.respondText(call.receive<ByteArray>().size.toString()) } }
                }
                val answer = client.post(PATH) { setBody(stalled) }
                answer.status shouldBe HttpStatusCode.RequestTimeout
                answer.headers[HttpHeaders.Connection].orEmpty() shouldContain "close"
            }
        }
    }
})
