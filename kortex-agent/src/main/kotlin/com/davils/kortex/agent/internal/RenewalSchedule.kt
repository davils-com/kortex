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

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kortex.network.enrollment.EnrollmentFailure
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal object RenewalSchedule {
    const val AT: Double = 0.5
    const val JITTER: Double = 0.1
    const val EXPIRING: Double = 0.25
    const val PERMANENT_STEP: Int = 16
    const val REMAINING_SHARE: Int = 8
    const val MAX_DOUBLINGS: Int = 16
    val MIN_BACKOFF: Duration = 1.seconds
    val MAX_BACKOFF: Duration = 5.minutes
    val MIN_PAUSE: Duration = 100.milliseconds

    fun plannedAt(validity: Validity, draw: Double): Instant {
        val fraction = AT + JITTER * (2.0 * draw - 1.0)
        return validity.notBefore + validity.lifetime * fraction
    }

    fun backoff(attempt: Int, remaining: Duration, draw: Double): Duration {
        val grown = MIN_BACKOFF * (1 shl attempt.coerceIn(minimumValue = 0, maximumValue = MAX_DOUBLINGS))
        val bound = maxOf(a = MIN_BACKOFF, b = minOf(a = MAX_BACKOFF, b = remaining / REMAINING_SHARE))
        val cap = minOf(a = grown, b = bound)
        return maxOf(a = MIN_PAUSE, b = cap * draw)
    }

    fun stepOf(failure: EnrollmentFailure): Int = when (failure) {
        EnrollmentFailure.Refused, EnrollmentFailure.Denied -> PERMANENT_STEP
        EnrollmentFailure.Unreachable, EnrollmentFailure.Unavailable, EnrollmentFailure.Malformed -> 1
    }

    fun healthOf(validity: Validity, now: Instant): Health {
        val remaining = validity.notAfter - now
        if (!remaining.isPositive()) return Health.down(ReasonCode.Reported)
        val isExpiring = remaining < validity.lifetime * EXPIRING
        return Health.degraded(ReasonCode.Reported).takeIf { isExpiring } ?: Health.Up
    }
}
