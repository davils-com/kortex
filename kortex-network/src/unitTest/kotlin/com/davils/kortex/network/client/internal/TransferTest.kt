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

import com.davils.kortex.network.client.internal.fixture.Described
import com.davils.kortex.network.client.internal.fixture.Wrapped
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.content.ChannelWriterContent
import io.ktor.http.content.OutgoingContent
import io.ktor.util.AttributeKey
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.toByteArray
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val PARTS: Int = 6
private const val LARGE: Int = 65_537
private const val DONE: String = "done"

private val limit: Duration = 10.seconds
private val part: ByteArray = byteArrayOf(1, 2, 3)

private val note: AttributeKey<String> = AttributeKey("note")

@OptIn(ExperimentalCoroutinesApi::class)
private fun TestScope.transfer(): Transfer = Transfer(testTimeSource)

private suspend fun read(content: OutgoingContent, transfer: Transfer, scope: CoroutineScope): ByteArray {
    val body = TransferredBody.of(content = content, transfer = transfer, scope = scope)
    val source = body.shouldBeInstanceOf<OutgoingContent.ReadChannelContent>()
    return source.readFrom().toByteArray()
}

@OptIn(ExperimentalCoroutinesApi::class)
class TransferTest : FunSpec({
    context("the time limit of an answer") {
        test("starts anew with every part of the body, so that a steady upload may take longer") {
            runTest {
                val transfer = transfer()
                val content = ChannelWriterContent(
                    body = {
                        repeat(PARTS) {
                            delay(limit / 2)
                            writeFully(part)
                            flush()
                        }
                    },
                    contentType = ContentType.Application.OctetStream,
                )
                val arrived = withinStandstill(transfer, limit, ::IOException) {
                    read(content, transfer, this@runTest)
                }
                arrived.size shouldBe PARTS * part.size
                transfer.isSourceDue shouldBe false
            }
        }

        test("runs out against the source when the body stops coming") {
            runTest {
                val transfer = transfer()
                val body = TransferredChannel(ByteChannel(), transfer)
                shouldThrow<IOException> { withinStandstill(transfer, limit, ::IOException) { body.toByteArray() } }
                currentTime.milliseconds shouldBe limit
                transfer.isSourceDue shouldBe true
            }
        }

        test("runs out against the endpoint when it takes no more of a body that is there, or after its end") {
            runTest {
                val untouched = transfer()
                shouldThrow<IOException> { withinStandstill(untouched, limit, ::IOException) { awaitCancellation() } }
                untouched.isSourceDue shouldBe false
                val sent = transfer()
                val body = TransferredChannel(ByteReadChannel(part), sent)
                shouldThrow<IOException> {
                    withinStandstill(sent, limit, ::IOException) {
                        body.toByteArray()
                        awaitCancellation()
                    }
                }
                sent.isSourceDue shouldBe false
            }
        }

        test("ends with the answer") {
            runTest {
                withinStandstill(transfer(), limit, ::IOException) { DONE } shouldBe DONE
                currentTime shouldBe 0L
            }
        }
    }

    context("the body of a call") {
        test("is followed when it is streamed or large and left as it is when it is small or empty") {
            runTest {
                val transfer = transfer()
                val large = ByteArrayContent(ByteArray(LARGE), ContentType.Application.OctetStream)
                read(large, transfer, this).size shouldBe LARGE
                val followed = TransferredBody.of(content = large, transfer = transfer, scope = this)
                followed.contentLength shouldBe LARGE.toLong()
                followed.contentType shouldBe ContentType.Application.OctetStream
                val small = ByteArrayContent(part)
                TransferredBody.of(content = small, transfer = transfer, scope = this) shouldBeSameInstanceAs small
                val empty = object : OutgoingContent.NoContent() {}
                TransferredBody.of(content = empty, transfer = transfer, scope = this) shouldBeSameInstanceAs empty
            }
        }

        test("is followed behind a wrapper and keeps everything the caller said about it") {
            runTest {
                val transfer = transfer()
                val wrapped = Wrapped(Described(part, DONE))
                read(wrapped, transfer, this) shouldBe part
                val followed = TransferredBody.of(content = wrapped, transfer = transfer, scope = this)
                followed.setProperty(note, DONE)
                wrapped.getProperty(note) shouldBe DONE
                followed.getProperty(note) shouldBe DONE
                followed.status shouldBe HttpStatusCode.Accepted
                followed.headers[Described.DIGEST] shouldBe DONE
                followed.trailers() shouldBe wrapped.trailers()
            }
        }
    }
})
