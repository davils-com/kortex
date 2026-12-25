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

import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.kapi.runtime.client.pipeline.CallPhase
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kapi.runtime.core.response.headersOf
import com.davils.kore.core.validation.validate
import com.davils.kortex.core.Rejection
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

private const val PAYMENTS: String = "payments"
private const val OK: Int = 200
private const val UNAVAILABLE: Int = 503
private const val GATEWAY_TIMEOUT: Int = 504
private const val GET: String = "GET"
private const val POST: String = "POST"
private const val PUT: String = "PUT"
private const val SUBJECT: String = "resilience"
private const val WARMUPS: Int = 8
private const val FEW_ATTEMPTS: Int = 2
private const val MANY_ATTEMPTS: Int = 4
private const val REFUSED_CALLS: Int = 40

private fun answerOf(status: Int, rejection: Rejection? = null): Exchange.Answered {
    val headers = rejection?.let { found -> headersOf(mapOf(Rejection.HEADER to listOf(found.token))) } ?: Headers.Empty
    return Exchange.Answered(status = status, headers = headers, content = ByteString())
}

private suspend fun attemptsOf(
    method: String,
    answers: List<Exchange>,
    calls: Int = 1,
    warmups: Int = WARMUPS,
    isHandledOnce: Boolean = false,
    configure: ResilienceBuilder.() -> Unit = {},
): Int = withTestService(configure = {
    kaddon {
        install(Clients) {
            discovery = Discovery { emptyList() }
            resilience(configure)
        }
    }
}) { tested ->
    val clients = checkNotNull(tested.addon(Clients))
    val script = List(warmups) { answerOf(OK) } + answers
    var sent = 0
    val described = mapOf(false to clients::api, true to clients::apiOnce).getValue(isHandledOnce)
    val client = described(PAYMENTS) {
        intercept(CallPhase.Send, "answer") { trip ->
            val answer = script[minOf(a = sent, b = script.lastIndex)]
            if (trip.exchange == null) sent += 1
            trip.withExchange(trip.exchange ?: answer)
        }
    }
    repeat(warmups) { client.execute(apiCall(operation = "warm", method = GET) { path("/warm") }) }
    repeat(calls) { client.execute(apiCall(operation = "pay", method = method) { path("/pay") }) }
    sent - warmups
}

class ResilienceTest : FunSpec({
    context("a call refused before any work") {
        test("is retried for overload and drain even when it is not idempotent") {
            listOf(Rejection.Overload, Rejection.Drain).forEach { rejection ->
                attemptsOf(GET, listOf(answerOf(UNAVAILABLE, rejection), answerOf(OK))) shouldBe 2
                attemptsOf(POST, listOf(answerOf(UNAVAILABLE, rejection), answerOf(OK))) shouldBe 2
            }
        }

        test("is never retried when it was refused for its deadline") {
            attemptsOf(GET, listOf(answerOf(GATEWAY_TIMEOUT, Rejection.Deadline), answerOf(OK))) shouldBe 1
        }
    }

    context("a call that failed otherwise") {
        test("is retried when it is idempotent and not when it is not") {
            attemptsOf(GET, listOf(answerOf(UNAVAILABLE), answerOf(OK))) shouldBe 2
            attemptsOf(POST, listOf(answerOf(UNAVAILABLE), answerOf(OK))) shouldBe 1
        }

        test("is tried at most the most attempts of the resilience") {
            attemptsOf(GET, listOf(answerOf(UNAVAILABLE)), configure = { maxAttempts = 2 }) shouldBe 2
        }

        test("is not retried once the budget of its service is spent") {
            val spent: ResilienceBuilder.() -> Unit = {
                retryRatio = 0.0
                minRetriesPerSecond = 0.0
            }
            attemptsOf(GET, listOf(answerOf(UNAVAILABLE), answerOf(OK)), configure = spent) shouldBe 1
        }
    }

    context("a call that must not be handled twice") {
        test("is retried only when it provably reached no handler") {
            val unsent = listOf(
                answerOf(UNAVAILABLE, Rejection.Overload),
                answerOf(UNAVAILABLE, Rejection.Drain),
                Exchange.Failed(CallFailure.Unreachable("ConnectException")),
                Exchange.Failed(CallFailure.Unreachable("UnreachableServiceException")),
            )
            val unknown = listOf(
                answerOf(UNAVAILABLE),
                answerOf(GATEWAY_TIMEOUT, Rejection.Deadline),
                Exchange.Failed(CallFailure.Unreachable("IOException")),
                Exchange.Failed(CallFailure.TimedOut),
            )
            val attempts = { exchange: Exchange -> listOf(exchange, answerOf(OK)) }
            unsent.map { exchange -> attemptsOf(PUT, attempts(exchange), isHandledOnce = true) } shouldBe
                List(unsent.size) { 2 }
            unknown.map { exchange -> attemptsOf(PUT, attempts(exchange), isHandledOnce = true) } shouldBe
                List(unknown.size) { 1 }
            attemptsOf(PUT, attempts(unknown.first())) shouldBe 2
        }
    }

    context("a service that keeps refusing calls") {
        test("gets fewer calls as the client throttles them locally") {
            val refused = listOf(answerOf(UNAVAILABLE, Rejection.Overload))
            val sent = attemptsOf(
                method = GET,
                answers = refused,
                calls = REFUSED_CALLS,
                warmups = 0,
                configure = { maxAttempts = 1 },
            )
            (sent < REFUSED_CALLS) shouldBe true
        }
    }

    context("the bounds") {
        test("take every value at its bounds") {
            val widest = ResilienceBuilder(Resilience.DEFAULT).apply {
                maxAttempts = ResilienceBuilder.MAX_ATTEMPTS
                retryRatio = ResilienceBuilder.MAX_RETRY_RATIO
                minRetriesPerSecond = ResilienceBuilder.MAX_RETRIES_PER_SECOND
                retryWindow = ResilienceBuilder.MAX_WINDOW
                throttleMultiplier = ResilienceBuilder.MAX_MULTIPLIER
                throttleWindow = ResilienceBuilder.MIN_WINDOW
            }
            widest.validate().isValid shouldBe true
        }

        test("refuse every value just past them, on both sides") {
            val past = 1.milliseconds
            val above = ResilienceBuilder(Resilience.DEFAULT).apply {
                maxAttempts = ResilienceBuilder.MAX_ATTEMPTS + 1
                retryRatio = ResilienceBuilder.MAX_RETRY_RATIO + 0.1
                minRetriesPerSecond = ResilienceBuilder.MAX_RETRIES_PER_SECOND + 1
                retryWindow = ResilienceBuilder.MAX_WINDOW + past
                throttleMultiplier = ResilienceBuilder.MAX_MULTIPLIER + 0.1
                throttleWindow = 2.hours
            }
            val below = ResilienceBuilder(Resilience.DEFAULT).apply {
                maxAttempts = 0
                retryRatio = -0.1
                minRetriesPerSecond = -1.0
                retryWindow = ResilienceBuilder.MIN_WINDOW - past
                throttleMultiplier = ResilienceBuilder.MIN_MULTIPLIER - 0.1
                throttleWindow = Duration.ZERO
            }
            listOf(above, below).forEach { builder ->
                val errors = builder.validate().errors
                errors.map { violation -> violation.path.toString() } shouldContainExactlyInAnyOrder listOf(
                    "maxAttempts",
                    "retryRatio",
                    "minRetriesPerSecond",
                    "retryWindow",
                    "throttleMultiplier",
                    "throttleWindow",
                )
            }
        }
    }

    context("a resilience as a value") {
        test("is equal to one with the same settings and names them") {
            val same = ResilienceBuilder(Resilience.DEFAULT).build()
            same shouldBe Resilience.DEFAULT
            same.hashCode() shouldBe Resilience.DEFAULT.hashCode()
            same shouldNotBe Any()
            same.toString() shouldContain "maxAttempts=3"
            Resilience.DEFAULT.validate(SUBJECT).isValid shouldBe true
        }

        test("of a target replaces that of the clients") {
            val builder = ClientsBuilder()
            builder.discovery = Discovery { emptyList() }
            builder.resilience { maxAttempts = FEW_ATTEMPTS }
            builder.target(PAYMENTS) { resilience { maxAttempts = MANY_ATTEMPTS } }
            val configuration = builder.build()
            configuration.resilienceOf(PAYMENTS).maxAttempts shouldBe MANY_ATTEMPTS
            configuration.resilienceOf("orders").maxAttempts shouldBe FEW_ATTEMPTS
        }
    }
})
