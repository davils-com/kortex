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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.core.coordination

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.fixture.Recording
import com.davils.kortex.core.coordination.fixture.Script
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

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
