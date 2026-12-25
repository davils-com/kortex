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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.Ticking
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val STARTED_AT: Long = 1_800_000_000L
private const val ALL: Int = 100
private const val STEP: Int = 8
private const val STEPS: Int = 10

class PanicTest : FunSpec({
    context("the panic of the endpoint controller") {
        test("begins when more than half of the ready instances vanish pass by pass, and is told once") {
            val clock = Ticking(Instant.fromEpochSeconds(STARTED_AT))
            val events = mutableListOf<ControlPlaneEvent>()
            val panic = Panic(DampeningPolicy(), clock.timeSource) { event -> events += event }
            panic.isHolding(ready = ALL, known = 0, longestTtl = Duration.ZERO) shouldBe false
            val held = (1..STEPS).map { step ->
                clock.now += 1.seconds
                panic.isHolding(ready = ALL - step * STEP, known = 0, longestTtl = Duration.ZERO)
            }
            held.count { isHeld -> !isHeld } shouldBe ALL / 2 / STEP
            val now = { panic.isHolding(ready = ALL - STEPS * STEP, known = 0, longestTtl = Duration.ZERO) }
            clock.now += 4.minutes
            now() shouldBe true
            clock.now += 1.minutes
            now() shouldBe false
            now() shouldBe false
            events.map { event -> event.toString() } shouldBe listOf(
                "PanicEntered(ready=44, previous=$ALL)",
                "PanicExited",
            )
        }

        test("stays away while the instances leave over a longer time, unless their leases last that long") {
            listOf(Duration.ZERO to false, 5.minutes to true).forEach { (ttl, isExpected) ->
                val clock = Ticking(Instant.fromEpochSeconds(STARTED_AT))
                val panic = Panic(DampeningPolicy(), clock.timeSource) { }
                val held = (0..STEPS).map { step ->
                    clock.now += 61.seconds
                    panic.isHolding(ready = ALL - step * STEP, known = 0, longestTtl = ttl)
                }
                held.any { isHeld -> isHeld } shouldBe isExpected
            }
        }

        test("begins anew with a leadership from the endpoints the leader finds") {
            val clock = Ticking(Instant.fromEpochSeconds(STARTED_AT))
            val panic = Panic(DampeningPolicy(), clock.timeSource) { }
            panic.isHolding(ready = ALL, known = ALL, longestTtl = Duration.ZERO) shouldBe false
            panic.begin()
            panic.isHolding(ready = 1, known = 2, longestTtl = Duration.ZERO) shouldBe false
            panic.begin()
            panic.isHolding(ready = 1, known = ALL, longestTtl = Duration.ZERO) shouldBe true
        }
    }
})
