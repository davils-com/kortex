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

package com.davils.kortex.network.enrollment.renewal

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.enrollment.EnrollmentFailure
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * When a certificate is renewed, how long an attempt waits after a failed one and how healthy a certificate is, for
 * the modules of Kortex that renew one.
 *
 * @since 1.0.0
 */
@DavilsInternal
public object RenewalSchedule {
    private const val AT: Double = 0.5
    private const val JITTER: Double = 0.1
    private const val EXPIRING: Double = 0.25

    /**
     * How far the pauses grow at once after a refusal, which rarely passes by itself.
     *
     * @since 1.0.0
     */
    public const val PERMANENT_STEP: Int = 16
    private const val REMAINING_SHARE: Int = 8
    private const val MAX_DOUBLINGS: Int = 16
    private val MIN_BACKOFF: Duration = 1.seconds
    private val MAX_BACKOFF: Duration = 5.minutes

    /**
     * The shortest pause between two attempts.
     *
     * @since 1.0.0
     */
    public val MIN_PAUSE: Duration = 100.milliseconds

    /**
     * Plans the renewal for half of the lifetime, give or take a tenth.
     *
     * @param validity the validity of the certificate.
     * @param draw a number between zero and one that spreads the renewals of many instances.
     * @return the moment.
     * @since 1.0.0
     */
    public fun plannedAt(validity: Validity, draw: Double): Instant {
        val fraction = AT + JITTER * (2.0 * draw - 1.0)
        return validity.notBefore + validity.lifetime * fraction
    }

    /**
     * Tells how long a new certificate is kept before the next renewal is planned.
     *
     * @param remaining the time the certificate has left.
     * @return a quarter of [remaining], at least a second.
     * @since 1.0.0
     */
    public fun restOf(remaining: Duration): Duration = (remaining * EXPIRING).coerceAtLeast(MIN_BACKOFF)

    /**
     * Draws the pause after a failed attempt, which doubles up to five minutes and an eighth of the remaining
     * life, and up to five minutes again once the certificate expired.
     *
     * @param attempt how far the pauses have grown.
     * @param remaining the time the certificate has left, zero or less once it expired.
     * @param draw a number between zero and one that spreads the attempts of many instances.
     * @return the pause, at least [MIN_PAUSE].
     * @since 1.0.0
     */
    public fun backoff(attempt: Int, remaining: Duration, draw: Double): Duration {
        val grown = MIN_BACKOFF * (1 shl attempt.coerceIn(minimumValue = 0, maximumValue = MAX_DOUBLINGS))
        val share = (remaining / REMAINING_SHARE).takeIf { remaining.isPositive() } ?: MAX_BACKOFF
        val bound = share.coerceIn(minimumValue = MIN_BACKOFF, maximumValue = MAX_BACKOFF)
        val cap = minOf(a = grown, b = bound)
        return maxOf(a = MIN_PAUSE, b = cap * draw)
    }

    /**
     * Tells how far a failure lets the pauses grow.
     *
     * @param failure the failure.
     * @return [PERMANENT_STEP] for a refusal, one for a failure that may pass.
     * @since 1.0.0
     */
    public fun stepOf(failure: EnrollmentFailure): Int = when (failure) {
        EnrollmentFailure.Refused, EnrollmentFailure.Denied -> PERMANENT_STEP
        EnrollmentFailure.Unreachable, EnrollmentFailure.Unavailable -> 1
        EnrollmentFailure.Malformed, EnrollmentFailure.Unusable -> 1
    }

    /**
     * Judges a certificate: up, degraded in the last quarter of its life and down once it expired.
     *
     * @param validity the validity of the certificate.
     * @param now the time.
     * @return the health.
     * @since 1.0.0
     */
    public fun healthOf(validity: Validity, now: Instant): Health {
        val remaining = validity.notAfter - now
        if (!remaining.isPositive()) return Health.down(ReasonCode.Reported)
        val isExpiring = remaining < validity.lifetime * EXPIRING
        return Health.degraded(ReasonCode.Reported).takeIf { isExpiring } ?: Health.Up
    }
}
