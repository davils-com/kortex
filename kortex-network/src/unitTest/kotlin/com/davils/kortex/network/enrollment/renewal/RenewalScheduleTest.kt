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

import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.enrollment.EnrollmentFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val start: Instant = Instant.fromEpochSeconds(1_800_000_000L)
private val tenHours: Validity = Validity(notBefore = start, notAfter = start + 10.hours)

class RenewalScheduleTest : FunSpec({
    context("the planned renewal") {
        test("falls at half of the lifetime, give or take a tenth") {
            RenewalSchedule.plannedAt(tenHours, draw = 0.0) shouldBe start + 4.hours
            RenewalSchedule.plannedAt(tenHours, draw = 0.5) shouldBe start + 5.hours
            RenewalSchedule.plannedAt(tenHours, draw = 1.0) shouldBe start + 6.hours
        }
    }

    context("the rest after a renewal") {
        test("is a quarter of the time the certificate has left and never shorter than a second") {
            RenewalSchedule.restOf(4.minutes) shouldBe 1.minutes
            RenewalSchedule.restOf(2.seconds) shouldBe 1.seconds
            RenewalSchedule.restOf(-1.hours) shouldBe 1.seconds
        }
    }

    context("the pause after a failed attempt") {
        test("doubles with every attempt up to five minutes and an eighth of the remaining life") {
            RenewalSchedule.backoff(attempt = 0, remaining = 10.hours, draw = 1.0) shouldBe 1.seconds
            RenewalSchedule.backoff(attempt = 3, remaining = 10.hours, draw = 1.0) shouldBe 8.seconds
            RenewalSchedule.backoff(attempt = 40, remaining = 10.hours, draw = 1.0) shouldBe 5.minutes
            RenewalSchedule.backoff(attempt = 40, remaining = 16.seconds, draw = 1.0) shouldBe 2.seconds
            RenewalSchedule.backoff(attempt = 40, remaining = 1.seconds, draw = 1.0) shouldBe 1.seconds
        }

        test("grows up to five minutes once the certificate expired") {
            RenewalSchedule.backoff(attempt = 1, remaining = 0.seconds, draw = 1.0) shouldBe 2.seconds
            RenewalSchedule.backoff(attempt = 40, remaining = 0.seconds, draw = 1.0) shouldBe 5.minutes
            RenewalSchedule.backoff(attempt = 40, remaining = -1.hours, draw = 1.0) shouldBe 5.minutes
        }

        test("is drawn below its cap and never shorter than a tenth of a second") {
            RenewalSchedule.backoff(attempt = 3, remaining = 10.hours, draw = 0.5) shouldBe 4.seconds
            RenewalSchedule.backoff(attempt = 3, remaining = 10.hours, draw = 0.0) shouldBe RenewalSchedule.MIN_PAUSE
        }

        test("grows the most after a refusal") {
            RenewalSchedule.stepOf(EnrollmentFailure.Denied) shouldBe RenewalSchedule.PERMANENT_STEP
            RenewalSchedule.stepOf(EnrollmentFailure.Refused) shouldBe RenewalSchedule.PERMANENT_STEP
            listOf(
                EnrollmentFailure.Unreachable,
                EnrollmentFailure.Unavailable,
                EnrollmentFailure.Malformed,
                EnrollmentFailure.Unusable,
            ).forEach { failure -> RenewalSchedule.stepOf(failure) shouldBe 1 }
        }
    }

    context("the health of the certificate") {
        test("is up, degraded in its last quarter and down once it expired") {
            RenewalSchedule.healthOf(tenHours, start + 5.hours).status shouldBe HealthStatus.Up
            RenewalSchedule.healthOf(tenHours, start + 7.hours + 30.minutes).status shouldBe HealthStatus.Up
            RenewalSchedule.healthOf(tenHours, start + 8.hours).status shouldBe HealthStatus.Degraded
            RenewalSchedule.healthOf(tenHours, start + 10.hours).status shouldBe HealthStatus.Down
        }
    }
})
