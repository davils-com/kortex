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

package com.davils.kortex.network.enrollment.renewal

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.random.Entropy
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.renewal.fixture.Attempts
import com.davils.kortex.network.enrollment.renewal.fixture.RENEWED
import com.davils.kortex.network.enrollment.renewal.fixture.Suspended
import com.davils.kortex.network.enrollment.renewal.fixture.fixed
import com.davils.kortex.network.enrollment.renewal.fixture.now
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val RECOVERED: String = "recovered"
private const val PREFIX: String = "kortex.test"

private val young: Validity = Validity(notBefore = now, notAfter = now + 10.hours)
private val expired: Validity = Validity(notBefore = now - 2.hours, notAfter = now - 1.hours)
private val brief: Validity = Validity(notBefore = now - 5.minutes, notAfter = now + 2.minutes)

private val highest: Entropy = Entropy { -1L }

private fun failing(failure: EnrollmentFailure): () -> Outcome<String, EnrollmentFailure> = { Outcome.Failure(failure) }

private val renewing: () -> Outcome<String, EnrollmentFailure> = { Outcome.Success(RENEWED) }

private fun MeterRegistry.total(name: String): Double {
    val families = snapshot().families
    val family = families.first { found -> found.descriptor.name.value == "$PREFIX.certificate.$name" }
    return family.points.sumOf { point -> (point as? SumPoint)?.value ?: (point as GaugePoint).value }
}

@OptIn(ExperimentalCoroutinesApi::class)
class RenewalTest : FunSpec({
    context("one attempt") {
        test("rotates and reports what it got and names what failed, a failure it threw included") {
            val attempts = Attempts(
                young,
                renewing,
                failing(EnrollmentFailure.Unavailable),
                { error("unreachable") },
            )
            val renewal = attempts.renewal()
            renewal.renew() shouldBe null
            renewal.renew() shouldBe EnrollmentFailure.Unavailable
            renewal.renew() shouldBe EnrollmentFailure.Unreachable
            attempts.rotated shouldBe listOf(RENEWED)
            attempts.report.told shouldBe listOf(RENEWED)
        }
    }

    context("the renewal of a certificate") {
        test("waits until its planned point and keeps trying until it renews") {
            runTest {
                val attempts = Attempts(
                    young,
                    failing(EnrollmentFailure.Unavailable),
                    failing(EnrollmentFailure.Denied),
                    renewing,
                )
                val renewal = attempts.renewal()
                renewal.untilPlanned() shouldBe 4.hours
                renewal.renewUntilDone()
                attempts.report.told shouldBe
                    listOf("failed Unavailable 1 10h", "failed Denied 17 10h", RENEWED)
            }
        }

        test("recovers once the authority refuses to renew for good") {
            runTest {
                val attempts = Attempts(young, failing(EnrollmentFailure.Denied))
                attempts.renewal(recovering = { Outcome.Success(RECOVERED) }).renewUntilDone()
                attempts.rotated shouldBe listOf(RECOVERED)
            }
        }

        test("tells once that the certificate expired") {
            runTest {
                val unreachable = failing(EnrollmentFailure.Unreachable)
                val attempts = Attempts(expired, unreachable, unreachable, renewing)
                val renewal = attempts.renewal()
                renewal.untilPlanned() shouldBe Duration.ZERO
                renewal.renewUntilDone()
                attempts.report.told.count { told -> told == "expired $expired" } shouldBe 1
            }
        }

        test("goes on after a certificate that could not be put into use") {
            runTest {
                val attempts = Attempts(young, renewing, renewing)
                val renewal = attempts.renewal(
                    rotate = { renewed ->
                        attempts.rotated += renewed
                        check(attempts.rotated.size > 1) { "The key of the anchor is not usable" }
                    },
                )
                renewal.renewUntilDone()
                attempts.rotated shouldBe listOf(RENEWED, RENEWED)
                attempts.report.told shouldBe listOf("failed Malformed 1 10h", RENEWED)
            }
        }

        test("tries again with growing pauses once the certificate expired, and rests the longest after a refusal") {
            val unreachable = failing(EnrollmentFailure.Unreachable)
            runTest {
                val attempts = Attempts(expired, unreachable, unreachable, unreachable, renewing)
                attempts.renewal(entropy = highest).renewUntilDone()
                currentTime.milliseconds shouldBe 14.seconds
            }
            runTest {
                val refused = failing(EnrollmentFailure.Refused)
                val attempts = Attempts(expired, refused, renewing)
                attempts.renewal(entropy = highest).renewUntilDone()
                currentTime.milliseconds shouldBe 5.minutes
            }
        }

        test("rests after a renewal even when the planned point of the new certificate already passed") {
            runTest {
                val attempts = Attempts(brief, renewing, renewing, renewing)
                val running = launch { attempts.renewal().run() }
                advanceTimeBy(29.seconds)
                attempts.rotated.size shouldBe 1
                advanceTimeBy(30.seconds)
                attempts.rotated.size shouldBe 2
                currentTime shouldBe 59.seconds.inWholeMilliseconds
                running.cancel()
            }
        }
    }

    context("a machine that was suspended") {
        test("renews within a minute of going on when the planned moment passed meanwhile") {
            runTest {
                val clock = Suspended { currentTime.milliseconds }
                val attempts = Attempts(young, renewing, clock = clock)
                val renewal = launch { attempts.renewal().run() }
                advanceTimeBy(1.hours)
                clock.asleep = 7.hours
                advanceTimeBy(1.minutes + 1.seconds)
                attempts.rotated shouldBe listOf(RENEWED)
                renewal.cancel()
            }
        }
    }

    context("the meters of a renewal") {
        test("count how the attempts ended and show the time that is left") {
            val meters = meterRegistry()
            val counted = RenewalMeters(prefix = PREFIX, meters = meters, clock = fixed, validity = { young })
            counted.renewed()
            counted.failed()
            meters.total("renewals") shouldBe 2.0
            meters.total("remaining") shouldBe 10.hours.inWholeSeconds.toDouble()
            val late = meterRegistry()
            RenewalMeters(prefix = PREFIX, meters = late, clock = fixed, validity = { expired })
            late.total("remaining") shouldBe 0.0
        }
    }

    context("the validity of a certificate") {
        test("spans its lifetime") {
            young.lifetime shouldBe 10.hours
            young.toString() shouldBe "Validity($now, ${now + 10.hours})"
        }
    }
})
