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

package com.davils.kortex.network.server.internal.failure

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.core.eventBus
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.ServerEvent
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import io.ktor.util.AttributeKey
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.utils.io.toByteArray
import io.ktor.utils.io.writeStringUtf8
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeout
import java.io.IOException
import kotlin.time.Duration.Companion.seconds

private const val FAILED: String = "kortex.server.calls.failed"
private const val REPORTED: Int = 4
private const val DETAIL: String = "synthetic detail"
private const val BROKEN: String = "broken"
private const val KEPT: String = "kept"
private const val LENGTH: Long = 5L

private val note: AttributeKey<String> = AttributeKey("note")
private val ending: Headers = headersOf(name = "Digest", value = "none")

private fun failuresOf(meters: MeterRegistry): Double {
    val family = meters.snapshot().families.firstOrNull { found -> found.descriptor.name.value == FAILED }
    return family?.points.orEmpty().sumOf { point -> (point as SumPoint).value }
}

private fun signalsOf(meters: MeterRegistry): FailureSignals =
    FailureSignals(exposure = Exposure.Public, events = null, meters = meters)

private fun contentOf(write: suspend (ByteWriteChannel) -> Unit): OutgoingContent.WriteChannelContent =
    object : OutgoingContent.WriteChannelContent() {
        override val contentType: ContentType = ContentType.Text.Plain
        override val contentLength: Long = LENGTH
        override val status: HttpStatusCode = HttpStatusCode.Accepted

        override fun trailers(): Headers = ending

        override suspend fun writeTo(channel: ByteWriteChannel) = write(channel)
    }

class FailureSignalsTest : FunSpec({
    context("the failures of a listener") {
        test("are reported by the type of their exception, and by none when there is none or it has no name") {
            coroutineScope {
                val bus = eventBus(this)
                val meters = meterRegistry()
                val signals = FailureSignals(exposure = Exposure.Mesh, events = bus, meters = meters)
                val seen = Channel<String>(Channel.UNLIMITED)
                bus[ServerEvent.TOPIC].consume(name = "probe") {
                    handle { envelope -> seen.send(envelope.payload.toString()) }
                }
                signals.failed(IOException(DETAIL))
                signals.failed(object : IOException(DETAIL) {})
                signals.troubled(IOException(DETAIL))
                signals.troubled(null)
                withTimeout(20.seconds) { List(REPORTED) { seen.receive() } } shouldBe listOf(
                    "CallFailed(Mesh, IOException)",
                    "CallFailed(Mesh, )",
                    "EngineTroubled(Mesh, IOException)",
                    "EngineTroubled(Mesh, unnamed)",
                )
                failuresOf(meters) shouldBe 2.0
                bus.close()
            }
        }
    }

    context("an answer that is written while its handler runs") {
        test("counts as failed when its writer fails, and not when its caller left before") {
            val meters = meterRegistry()
            val watched = WatchedContent(contentOf { throw IOException(BROKEN) }, signalsOf(meters))
            val left = ByteChannel()
            left.cancel(IOException("The caller left"))
            shouldThrow<IOException> { watched.writeTo(left) }.message shouldBe BROKEN
            failuresOf(meters) shouldBe 0.0
            shouldThrow<IOException> { watched.writeTo(ByteChannel()) }.message shouldBe BROKEN
            failuresOf(meters) shouldBe 1.0
        }

        test("keeps everything the handler said about it") {
            val meters = meterRegistry()
            val content = contentOf { channel -> channel.writeStringUtf8("whole") }
            val watched = WatchedContent(content, signalsOf(meters))
            watched.setProperty(note, KEPT)
            watched.getProperty(note) shouldBe KEPT
            content.getProperty(note) shouldBe KEPT
            watched.contentType shouldBe ContentType.Text.Plain
            watched.contentLength shouldBe LENGTH
            watched.status shouldBe HttpStatusCode.Accepted
            watched.trailers() shouldBe ending
            val channel = ByteChannel()
            watched.writeTo(channel)
            channel.flushAndClose()
            channel.toByteArray().decodeToString() shouldBe "whole"
            failuresOf(meters) shouldBe 0.0
        }
    }
})
