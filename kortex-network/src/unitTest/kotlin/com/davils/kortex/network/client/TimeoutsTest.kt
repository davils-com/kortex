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

import com.davils.kortex.fixture.configuration.checkRoundTrips
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val moment: Duration = 1.milliseconds

private fun refusalsOf(connect: Duration, answer: Duration): List<String> {
    val builder = TimeoutsBuilder()
    builder.connect = connect
    builder.answer = answer
    return builder.validate().errors.map { violation -> "${violation.path} ${violation.code.value}" }
}

class TimeoutsTest : FunSpec({
    context("the timeouts") {
        test("start at their defaults") {
            val timeouts = TimeoutsBuilder().build()
            timeouts shouldBe Timeouts.DEFAULT
            timeouts.toString() shouldBe "Timeouts(connect=3s, answer=10s)"
        }

        test("refuse durations out of their range and take its ends") {
            val refused = listOf("connect kortex.client.out-of-range", "answer kortex.client.out-of-range")
            val tooShort = TimeoutsBuilder.MIN_TIMEOUT - moment
            val tooLong = TimeoutsBuilder.MAX_TIMEOUT + moment
            refusalsOf(connect = tooShort, answer = tooShort) shouldContainExactly refused
            refusalsOf(connect = tooLong, answer = tooLong) shouldContainExactly refused
            refusalsOf(connect = TimeoutsBuilder.MIN_TIMEOUT, answer = TimeoutsBuilder.MAX_TIMEOUT).shouldBeEmpty()
        }

        test("are compared by both durations") {
            val timeouts = Timeouts(connect = 2.seconds, answer = 5.seconds)
            timeouts shouldBe Timeouts(connect = 2.seconds, answer = 5.seconds)
            timeouts.hashCode() shouldBe Timeouts(connect = 2.seconds, answer = 5.seconds).hashCode()
            timeouts shouldNotBe Timeouts(connect = 1.seconds, answer = 5.seconds)
            timeouts shouldNotBe Timeouts(connect = 2.seconds, answer = 4.seconds)
            timeouts shouldNotBe "timeouts"
        }
    }

    context("the timeouts of a section") {
        test("round-trip and are compared by both durations") {
            val full = ClientsTimeouts(connect = 2.seconds, answer = 5.seconds)
            checkRoundTrips(ClientsTimeouts.serializer(), empty = ClientsTimeouts(), full = full)
            full.toString() shouldBe "ClientsTimeouts(connect=2s, answer=5s)"
            full shouldNotBe "timeouts"
            full.hashCode() shouldBe ClientsTimeouts(connect = 2.seconds, answer = 5.seconds).hashCode()
        }
    }
})
