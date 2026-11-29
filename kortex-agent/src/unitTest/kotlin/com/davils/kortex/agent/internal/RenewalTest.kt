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

package com.davils.kortex.agent.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val now: Instant = Instant.fromEpochSeconds(1_800_000_000L)

private val fixed: Clock = object : Clock {
    override fun now(): Instant = now
}

class RenewalTest : FunSpec({
    context("the renewal of a certificate") {
        test("waits half of the remaining life, at least the floor, and rotates only what it got") {
            val rotated = mutableListOf<String>()
            val answers = ArrayDeque(listOf<() -> String?>({ "first" }, { null }, { error("unreachable") }))
            var expiry = now + 10.minutes
            val renewal = Renewal(
                renewing = { answers.removeFirst().invoke() },
                expiry = { expiry },
                rotate = { renewed -> rotated += renewed },
                clock = fixed,
                floor = 1.seconds,
            )
            renewal.pause() shouldBe 5.minutes
            expiry = now
            renewal.pause() shouldBe 1.seconds
            renewal.renew()
            renewal.renew()
            renewal.renew()
            rotated shouldBe listOf("first")
        }

        test("renews again and again while it runs") {
            var renewals = 0
            val renewal = Renewal(
                renewing = {
                    renewals += 1
                    "renewed"
                },
                expiry = { Clock.System.now() },
                rotate = { },
                clock = Clock.System,
                floor = 10.milliseconds,
            )
            val running = launch { renewal.run() }
            withTimeout(10.seconds) {
                while (renewals < 2) delay(10.milliseconds)
            }
            running.cancel()
        }
    }
})
