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

import com.davils.kortex.network.server.internal.admission.BodyWaiting
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val PROGRESS: Int = 1_024
private const val PARTS: Int = 5

private val patience: Duration = 10.seconds
private val pause: Duration = 6.seconds

private fun TestScope.sending(size: Int): ByteChannel {
    val body = ByteChannel()
    backgroundScope.launch {
        repeat(PARTS) {
            delay(pause)
            body.writeFully(ByteArray(size))
            body.flush()
        }
        body.flushAndClose()
    }
    return body
}

private fun limited(
    body: ByteReadChannel,
    timeSource: TimeSource,
    waiting: BodyWaiting = BodyWaiting(),
): ByteReadChannel = LimitedBody(
    body = body,
    timeout = patience,
    timeSource = timeSource,
    waiting = waiting,
) { error("exceeded") }

private suspend fun received(limited: ByteReadChannel): Int {
    val buffer = ByteArray(PROGRESS)
    var total = 0
    var count = limited.readAvailable(buffer = buffer, offset = 0, length = buffer.size)
    while (count >= 0) {
        total += count
        count = limited.readAvailable(buffer = buffer, offset = 0, length = buffer.size)
    }
    return total
}

@OptIn(ExperimentalCoroutinesApi::class)
class LimitedBodyTest : FunSpec({
    context("a body with a timeout") {
        test("may take longer as a whole when every pause brings a kibibyte") {
            runTest {
                received(limited(sending(PROGRESS), testScheduler.timeSource)) shouldBe PROGRESS * PARTS
            }
        }

        test("adds up the pauses that bring less") {
            runTest {
                val body = limited(sending(PROGRESS - 1), testScheduler.timeSource)
                shouldThrow<IllegalStateException> { received(body) }
                testScheduler.currentTime shouldBe patience.inWholeMilliseconds
            }
        }

        test("does not count the time its reader takes") {
            runTest {
                val waiting = BodyWaiting()
                val limited = limited(sending(1), testScheduler.timeSource, waiting)
                limited.awaitContent() shouldBe true
                delay(patience)
                limited.awaitContent() shouldBe true
                waiting.total shouldBe pause
            }
        }
    }
})
