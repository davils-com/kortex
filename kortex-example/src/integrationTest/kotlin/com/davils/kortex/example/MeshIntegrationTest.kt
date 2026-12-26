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

package com.davils.kortex.example

import com.davils.kortex.core.launch.LaunchExit
import com.davils.kortex.example.fixture.Example
import com.davils.kortex.example.fixture.Example.Companion.controlPlanes
import com.davils.kortex.example.fixture.Example.Companion.withExample
import com.davils.kortex.example.payment.api.client.PaymentPaymentsClient
import com.davils.kortex.example.payment.api.operation.PaymentFindResult
import com.davils.kortex.fixture.server.Docker
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 600_000L
private const val FORBIDDEN: Int = 403
private const val CENTS: String = "12000"
private const val MET: String = "met"
private const val LOST: String = "payment-2"
private const val FIRST: String = "order-0001"
private const val OPEN: String = "select count(*) from booking where closed_with is null"
private const val OWNER: String = "ada"
private const val CUSTOMER: String = "miriam"
private const val FORBIDDEN_REPLY: String = "403"
private const val PERIODS: String = "select count(*) from closing"
private val quiet: Duration = 3.seconds
private val bookers: List<String> = listOf("payment-1", LOST, "payment-3")

private suspend fun Example.booked(key: String): String {
    val exit = answered { operator("book", key, CENTS) }
    exit.errors shouldBe ""
    return exit.output
}

private suspend fun Example.areMet() {
    eventuallyIs(service = AI, condition = MET, ready = 3)
    eventuallyIs(service = PAYMENT, condition = MET, ready = 3)
    eventuallyIs(service = AUTH, condition = MET, ready = 2)
}

private suspend fun Example.done(vararg words: String): String {
    val exit = operator(*words)
    exit.errors shouldBe ""
    return exit.output
}

private suspend fun Example.isPaying(key: String, cents: String = CENTS): Boolean {
    val exit = operator("pay", CUSTOMER, key, cents)
    return exit.errors.isEmpty()
}

class MeshIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("three control planes, three agents that assess and three that book").config(Docker.isAvailable) {
        withExample { example ->
            test("meet the fleets the operator described") {
                example.areMet()
            }

            test("book a payment once, however many instances take the same call at once and again") {
                val calls = bookers + bookers
                val answers = coroutineScope {
                    val booking = calls.map { name ->
                        async { example.answered { example.operatorTo(name, "book", FIRST, CENTS) } }
                    }
                    booking.awaitAll()
                }
                val outputs = answers.map { exit -> exit.output }
                outputs.toSet() shouldHaveSize 1
                outputs.first() shouldContain "$FIRST booked as"
            }

            test("refuse another payment under the same key and one that is too risky, and answer a question") {
                example.operator("book", FIRST, "13000").errors shouldContain "Conflict"
                example.operator("book", "order-0002", "990000").errors shouldContain "UnprocessableContent"
                example.operator("ask", "how", "are", "you").output shouldContain "3 words"
            }

            test("keep a payment in Postgres, hand its receipt to Redis and close every period once") {
                val stores = example.stores
                stores.count("select count(*) from booking where key = '$FIRST'") shouldBe 1L
                example.eventually("a receipt") {
                    val waiting = stores.count("select count(*) from kostgres_outbox.outbox_message")
                    waiting == 0L && FIRST in stores.redis.execute("--scan")
                }
                example.eventually("a closed period") {
                    stores.count(OPEN) == 0L
                }
                val payments = stores.count("select count(*) from booking")
                stores.count("select sum(payments) from closing") shouldBe payments
            }

            test("pause a job and let it go on when a file of the configuration changes") {
                example.pauseClosing(isPaused = true)
                example.eventually("a paused job") {
                    val before = example.stores.count(PERIODS)
                    delay(quiet)
                    example.stores.count(PERIODS) == before
                }
                example.booked("order-0005")
                example.stores.count(OPEN) shouldBe 1L
                example.pauseClosing(isPaused = false)
                example.eventually("a closed period") { example.stores.count(OPEN) == 0L }
            }

            test("refuse an agent whose join token was used before") {
                example.startUnwatched("ai-1").code shouldBe LaunchExit.CONFIGURATION
            }

            test("let a person join with a second factor, but not pay without a role") {
                example.done("join", OWNER) shouldContain "signed in"
                example.done("join", CUSTOMER) shouldContain "signed in"
                example.operator("pay", CUSTOMER, "shop-0001", CENTS).errors shouldContain FORBIDDEN_REPLY
            }

            test("let a person pay as soon as the owner made them a customer, and no more than a customer may") {
                example.eventually("the permissions of the agents") {
                    val owned = example.operator("own", OWNER)
                    "a customer may pay" in owned.output
                }
                example.done("trust", OWNER, CUSTOMER)
                example.eventually("a payment of a customer") { example.isPaying("shop-0002") }
                example.operator("pay", CUSTOMER, "shop-0003", "50001").errors shouldContain "403, refused"
                example.stores.count("select count(*) from booking where key like 'shop-%'") shouldBe 1L
            }

            test("know the people on every instance, also without the first one") {
                example.nodeOf("auth-1").kill()
                example.operatorTo("auth-2", "pay", CUSTOMER, "shop-0004", CENTS).errors shouldBe ""
                example.handOutTokens()
                example.start("auth-1")
                example.areMet()
            }

            test("let a person sign in again with the next code of their app") {
                example.eventually(what = "a code that was not used yet", every = 10.seconds) {
                    val exit = example.operator("join", CUSTOMER)
                    "signed in again" in exit.output
                }
                example.eventually("the first instance") { example.isPaying("shop-0005") }
            }

            test("refuse a person within seconds after the owner took the role back") {
                example.done("distrust", OWNER, CUSTOMER)
                example.eventually("a refusal") {
                    val exit = example.operator("pay", CUSTOMER, "shop-0006", CENTS)
                    FORBIDDEN_REPLY in exit.errors
                }
            }

            test("deny a call that no policy allows") {
                val answered = CompletableDeferred<PaymentFindResult>()
                example.asService(AI) { mesh ->
                    val payments = PaymentPaymentsClient(mesh.api(PAYMENT))
                    answered.complete(payments.find(FIRST))
                }
                answered.await().shouldBeInstanceOf<PaymentFindResult.Unexpected>().status shouldBe FORBIDDEN
            }

            test("take a fourth agent, report it as surplus and let it go in an orderly way") {
                val surplus = example.start("ai-4")
                example.eventuallyIs(service = AI, condition = "surplus", ready = 4)
                example.operator("drain", example.addressOf("ai-4")).errors shouldBe ""
                surplus.ended() shouldBe LaunchExit.SUCCESS
                example.eventuallyIs(service = AI, condition = MET, ready = 3, stale = 0)
            }

            test("go on without an agent that died, and keep the rest from being drained") {
                example.nodeOf(LOST).kill()
                example.booked("order-0003")
                example.eventuallyIs(service = PAYMENT, condition = "degraded", ready = 2)
                example.operator("drain", example.addressOf("payment-1")).errors shouldContain "keeps running"
                example.handOutTokens()
                example.start(LOST)
                example.eventuallyIs(service = PAYMENT, condition = MET, ready = 3)
            }

            test("close every period once although each instance that may close them dies in turn") {
                bookers.forEach { name ->
                    example.nodeOf(name).kill()
                    example.booked("order-$name")
                    example.eventuallyIs(service = PAYMENT, condition = "degraded", ready = 2)
                    example.eventually("a period closed without $name") { example.stores.count(OPEN) == 0L }
                    example.handOutTokens()
                    example.start(name)
                    example.areMet()
                }
                example.stores.count("select sum(payments) from closing") shouldBe
                    example.stores.count("select count(*) from booking")
            }

            test("go on without a member of etcd and without each control plane in turn") {
                example.etcd.kill(0)
                controlPlanes.forEach { name ->
                    example.nodeOf(name).kill()
                    listOf("a", "b", "c").forEach { suffix -> example.booked("order-$name-$suffix") }
                    example.start(name)
                    example.areMet()
                }
            }

            test("answer without any control plane, but book nothing until one is back") {
                val booked = example.booked(FIRST)
                controlPlanes.forEach { name -> example.nodeOf(name).kill() }
                example.operator("ask", "who", "are", "you").output shouldContain "3 words"
                example.operator("book", "order-0004", CENTS).errors shouldContain "ServiceUnavailable"
                controlPlanes.forEach { name -> example.start(name) }
                example.areMet()
                example.booked(FIRST) shouldBe booked
                example.booked("order-0004")
            }
        }
    }
})
