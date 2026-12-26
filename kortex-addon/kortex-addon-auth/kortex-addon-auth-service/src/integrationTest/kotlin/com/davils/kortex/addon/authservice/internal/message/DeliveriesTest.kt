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

package com.davils.kortex.addon.authservice.internal.message

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Post
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val RECIPIENT: String = "miriam@example.org"
private const val PROOF: String = "proof"
private const val MANY: Int = 50
private const val BATCH: Int = 20
private const val FAILURES: Int = 3

private suspend fun bench(block: suspend (LoginBench) -> Unit) {
    AuthDatabase(Servers.shared()).migrated { database -> block(LoginBench.of(database)) }
}

private suspend fun LoginBench.enqueue(count: Int = 1) {
    within {
        val messages = Messages(transaction = this, tenant = tenantId, tools = tools)
        repeat(count) {
            val message = Message(MessageKind.VerifyAddress, RECIPIENT, SecretText.of(PROOF))
            messages.enqueue(message, clock.now())
        }
    }
}

private fun LoginBench.deliveries(post: Post): Deliveries =
    Deliveries(database = tenants, tools = tools, sender = post, signals = post.signals)

private suspend fun LoginBench.deliver(post: Post): Int {
    val delivered = deliveries(post).deliver()
    return delivered.orThrow()
}

class DeliveriesTest : FunSpec({
    context("the messages to the users") {
        test("reach the sender in the clear once and are gone afterwards") {
            bench { bench ->
                bench.enqueue()
                val post = Post()
                bench.deliver(post) shouldBe 1
                bench.deliver(post) shouldBe 0
                val message = post.sent.single()
                message.kind shouldBe MessageKind.VerifyAddress
                message.recipient shouldBe RECIPIENT
                message.token?.reveal { text -> text.concatToString() } shouldBe PROOF
                "$message".contains(RECIPIENT) shouldBe false
                bench.mailed().shouldBeEmpty()
            }
        }

        test("leave in one go, however many wait") {
            bench { bench ->
                bench.enqueue(MANY)
                val post = Post()
                val last = bench.deliveries(post).deliverAll()
                last.orThrow() shouldBe MANY % BATCH
                post.sent.size shouldBe MANY
            }
        }

        test("tell what happened when there is nothing to prove") {
            bench { bench ->
                bench.within {
                    val messages = Messages(transaction = this, tenant = bench.tenantId, tools = bench.tools)
                    messages.enqueue(Message(MessageKind.NewDevice, RECIPIENT), bench.clock.now())
                }
                val post = Post()
                bench.deliver(post) shouldBe 1
                post.sent.single().token shouldBe null
            }
        }

        test("stay when the database is gone before they are answered") {
            val storage = AuthDatabase(Servers.shared())
            storage.migrated { database ->
                val bench = LoginBench.of(database)
                bench.enqueue()
                val post = Post {
                    storage.revoke("messages")
                    MessageOutcome.Refused
                }
                bench.deliver(post) shouldBe 1
                val late = bench.deliveries(post).deliverAll()
                late.failureOrNull().shouldNotBeNull()
            }
        }

        test("are shared by the instances without one twice") {
            bench { bench ->
                bench.enqueue(MANY)
                val post = Post()
                val counts = coroutineScope {
                    val instances = List(FAILURES) { async { bench.deliver(post) } }
                    instances.awaitAll()
                }
                counts.sum() shouldBe MANY
                post.sent.size shouldBe MANY
            }
        }

        test("are tried again with growing pauses, also when the sender throws") {
            bench { bench ->
                bench.enqueue()
                val outcomes = ArrayDeque(listOf({ MessageOutcome.Later }, { error(PROOF) }, { MessageOutcome.Later }))
                val post = Post { outcomes.removeFirstOrNull()?.invoke() ?: MessageOutcome.Delivered }
                val counts = listOf(0.seconds, 19.seconds, 1.seconds, 39.seconds, 1.seconds).map { pause ->
                    bench.clock.advance(pause)
                    bench.deliver(post)
                }
                counts shouldContainExactly listOf(1, 0, 1, 0, 1)
                post.signals.isTroubled shouldBe true
                bench.clock.advance(2.minutes)
                bench.deliver(post) shouldBe 1
                post.signals.isTroubled shouldBe false
            }
        }

        test("are dropped when they are refused, wait for a day or cannot be opened") {
            bench { bench ->
                bench.enqueue()
                val post = Post { MessageOutcome.Refused }
                bench.deliver(post) shouldBe 1
                bench.mailed().shouldBeEmpty()
                bench.enqueue()
                bench.clock.advance(24.hours)
                post.outcome = { MessageOutcome.Later }
                bench.deliver(post) shouldBe 1
                bench.mailed().shouldBeEmpty()
                bench.enqueue()
                bench.execute("update kortex_auth.messages set kind = 'other'")
                bench.deliver(post) shouldBe 1
                bench.mailed().shouldBeEmpty()
                bench.enqueue()
                bench.execute("update kortex_auth.messages set sealed = decode('00', 'hex')")
                bench.deliver(post) shouldBe 1
                bench.mailed().shouldBeEmpty()
                post.sent.size shouldBe 2
            }
        }
    }
})
