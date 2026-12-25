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

@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class, ExperimentalCoroutinesApi::class)

package com.davils.kortex.core.coordination

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.fixture.Recording
import com.davils.kortex.core.coordination.fixture.Script
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SEVENTH: Long = 7L
private const val SECOND: Long = 2L
private const val THIRD: Long = 3L
private const val FOURTH: Long = 4L
private const val FIFTH: Long = 5L
private const val LEASE: String = "lease"
private const val TRANSITIONS: Int = 3
private const val KEY: String = "key"

private val ttl: Duration = 3.seconds

class CoordinationTest : FunSpec({
    context("a campaign") {
        test("leads while the lease is held, keeps leading through failures within two thirds of its time to live") {
            runTest {
                val held = Acquisition.Held(Fence(SEVENTH))
                val script = Script(listOf(held, Acquisition.Failed, held, Acquisition.Failed, Acquisition.Failed))
                val leaderships = campaigned(
                    ttl = ttl,
                    timeSource = testScheduler.timeSource,
                    acquire = { script.acquire() },
                    release = { fence -> script.released += fence },
                )
                leaderships.take(TRANSITIONS).toList() shouldContainExactly listOf(
                    Leadership.Following,
                    Leadership.Leading(Fence(SEVENTH)),
                    Leadership.Following,
                )
                script.released shouldBe emptyList()
            }
        }

        test("follows after two thirds of the time to live although its attempt to renew never returns") {
            runTest {
                val attempts = AtomicInt(0)
                val slow = 500.milliseconds
                val leaderships = campaigned(
                    ttl = ttl,
                    timeSource = testScheduler.timeSource,
                    acquire = {
                        if (attempts.incrementAndFetch() > 1) awaitCancellation()
                        delay(slow)
                        Acquisition.Held(Fence(SEVENTH))
                    },
                    release = { },
                )
                val told = leaderships.take(TRANSITIONS).map { leadership -> leadership to currentTime.milliseconds }
                told.toList() shouldContainExactly listOf(
                    Leadership.Following to Duration.ZERO,
                    Leadership.Leading(Fence(SEVENTH)) to slow,
                    Leadership.Following to 2.seconds,
                )
                attempts.load() shouldBe 2
            }
        }

        test("follows once the time to live passed while the machine was suspended, until the lease is confirmed") {
            runTest {
                val suspended = MutableStateFlow(Duration.ZERO)
                val clock = object : Clock {
                    override fun now(): Instant = Instant.fromEpochMilliseconds(currentTime) + suspended.value
                }
                val script = Script(listOf(Acquisition.Held(Fence(SECOND)), Acquisition.Held(Fence(THIRD))))
                val leaderships = campaigned(
                    ttl = 1.minutes,
                    timeSource = testScheduler.timeSource,
                    clock = clock,
                    acquire = { script.acquire() },
                    release = { },
                )
                launch {
                    delay(5.seconds)
                    suspended.value = 10.minutes
                }
                val told = leaderships.take(FOURTH.toInt()).map { leadership -> leadership to currentTime.milliseconds }
                val seen = told.toList()
                seen.map { (leadership, _) -> leadership } shouldContainExactly listOf(
                    Leadership.Following,
                    Leadership.Leading(Fence(SECOND)),
                    Leadership.Following,
                    Leadership.Leading(Fence(THIRD)),
                )
                seen.last().second shouldBeLessThan 7.seconds
            }
        }

        test("ends although its lease cannot be released") {
            runTest {
                val leaderships = campaigned(
                    ttl = ttl,
                    timeSource = testScheduler.timeSource,
                    acquire = { Acquisition.Held(Fence(SEVENTH)) },
                    release = { awaitCancellation() },
                )
                val told = leaderships.take(2).toList()
                told.last() shouldBe Leadership.Leading(Fence(SEVENTH))
                currentTime.milliseconds shouldBe 1.seconds
            }
        }

        test("follows as long as it never reached the lease") {
            runTest {
                val script = Script(listOf(Acquisition.Failed))
                val leaderships = campaigned(
                    ttl = ttl,
                    timeSource = testScheduler.timeSource,
                    acquire = { script.acquire() },
                    release = { fence -> script.released += fence },
                )
                leaderships.take(1).toList() shouldContainExactly listOf(Leadership.Following)
                script.released shouldBe emptyList()
            }
        }

        test("fails when the lease is refused for good, and releases the tenure it held") {
            runTest {
                val script = Script(listOf(Acquisition.Held(Fence(SECOND)), Acquisition.Rejected))
                val leaderships = campaigned(
                    ttl = ttl,
                    timeSource = testScheduler.timeSource,
                    acquire = { script.acquire() },
                    release = { fence -> script.released += fence },
                )
                shouldThrow<IllegalArgumentException> { leaderships.collect { } }
                script.released shouldBe listOf(Fence(SECOND))
            }
        }

        test("follows while another holder holds the lease and releases its own tenure when it ends") {
            runTest {
                val script = Script(listOf(Acquisition.Refused, Acquisition.Held(Fence(SECOND)), Acquisition.Refused))
                val leaderships = campaigned(
                    ttl = ttl,
                    timeSource = testScheduler.timeSource,
                    acquire = { script.acquire() },
                    release = { fence -> script.released += fence },
                )
                leaderships.take(2).toList() shouldContainExactly listOf(
                    Leadership.Following,
                    Leadership.Leading(Fence(SECOND)),
                )
                script.released shouldBe listOf(Fence(SECOND))
            }
        }
    }

    context("the values of coordination") {
        test("name themselves and refuse a fence below one") {
            shouldThrow<IllegalArgumentException> { Fence(0L) }
            Leadership.Leading(Fence(THIRD)).toString() shouldBe "Leading($THIRD)"
            Leadership.Leading(Fence(THIRD)).hashCode() shouldBe Fence(THIRD).hashCode()
            (Leadership.Leading(Fence(THIRD)) == Leadership.Leading(Fence(FOURTH))) shouldBe false
            Leadership.Following.toString() shouldBe "Following"
            Acquisition.Held(Fence(FIFTH)).toString() shouldBe "Held($FIFTH)"
            listOf(Acquisition.Refused, Acquisition.Failed).map(Any::toString) shouldBe listOf("Refused", "Failed")
            Acquisition.Rejected.toString() shouldBe "Rejected"
            val failures = listOf(
                CoordinationFailure.Fenced,
                CoordinationFailure.Invalid,
                CoordinationFailure.Denied,
                CoordinationFailure.Indeterminate,
                CoordinationFailure.Unavailable,
            )
            failures.map(Any::toString) shouldBe listOf("Fenced", "Invalid", "Denied", "Indeterminate", "Unavailable")
            Claim.entries shouldBe listOf(Claim.CLAIMED, Claim.TAKEN)
            Coordinations.name shouldBe "kortex.coordination"
        }
    }

    context("a coordination deferred until its addon started") {
        test("waits for it and then hands every call on") {
            runTest {
                val started = CompletableDeferred<Coordination>()
                val deferred = DeferredCoordination(started)
                deferred.toString() shouldBe "DeferredCoordination"
                started.complete(Recording)
                deferred.campaign(lease = LEASE, holder = "holder", ttl = ttl).toList() shouldBe
                    listOf(Leadership.Following, Leadership.Leading(Fence(1L)))
                deferred.claim(
                    lease = LEASE,
                    fence = Fence(1L),
                    key = KEY,
                    retention = ttl,
                ) shouldBe Outcome.Success(Claim.CLAIMED)
                deferred.load(lease = LEASE, key = KEY) shouldBe Outcome.Success("key")
                deferred.save(
                    lease = LEASE,
                    fence = Fence(1L),
                    key = KEY,
                    value = "value",
                ) shouldBe Outcome.Success(Unit)
                deferred.remove(
                    lease = LEASE,
                    fence = Fence(1L),
                    key = KEY,
                ) shouldBe Outcome.Failure(CoordinationFailure.Fenced)
            }
        }
    }
})
