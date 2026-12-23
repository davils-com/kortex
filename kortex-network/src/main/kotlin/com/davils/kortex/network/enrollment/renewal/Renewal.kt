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

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.random.Entropy
import com.davils.kore.core.random.nextFraction
import com.davils.kortex.network.enrollment.EnrollmentFailure
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration

/**
 * Renews a certificate at half of its lifetime, give or take a tenth, and tries again with growing pauses until it
 * succeeds, for the modules of Kortex that renew one. Not thread-safe: one coroutine runs it.
 *
 * @param T what an attempt yields.
 * @param renewing asks for the next certificate; a failure it throws counts as [EnrollmentFailure.Unreachable].
 * @param validity the validity of the current certificate.
 * @param rotate puts what an attempt yielded into use.
 * @param recovering asks for a certificate without the current one, once that expired or was refused; `null` when there
 *   is no such way.
 * @param clock the time.
 * @param entropy spreads the moments of the attempts.
 * @param report learns how every attempt ended.
 * @since 1.0.0
 */
@DavilsInternal
public class Renewal<T : Any>(
    private val renewing: suspend () -> Outcome<T, EnrollmentFailure>,
    private val validity: () -> Validity,
    private val rotate: (T) -> Unit,
    private val recovering: (suspend () -> Outcome<T, EnrollmentFailure>)? = null,
    private val clock: Clock,
    private val entropy: Entropy,
    private val report: RenewalReport,
) {
    /**
     * Waits for the planned moment and renews, again and again, until its coroutine is cancelled. A new certificate is
     * kept for at least a quarter of the time it has left, so that one that lives so briefly that its planned moment
     * already passed when it was issued does not renew without a pause.
     *
     * @return never.
     * @since 1.0.0
     */
    public suspend fun run(): Nothing {
        while (true) {
            delay(untilPlanned())
            renewUntilDone()
            delay(RenewalSchedule.restOf(validity().notAfter - clock.now()))
        }
    }

    /**
     * Tells how long to wait before the next renewal.
     *
     * @return the time left until then, zero when it passed.
     * @since 1.0.0
     */
    public fun untilPlanned(): Duration {
        val planned = RenewalSchedule.plannedAt(validity(), entropy.nextFraction())
        return (planned - clock.now()).coerceAtLeast(Duration.ZERO)
    }

    /**
     * Tries until an attempt succeeds.
     *
     * @since 1.0.0
     */
    public suspend fun renewUntilDone() {
        var attempt = 0
        var isExpiryReported = false
        var isStranded = false
        while (true) {
            val failure = renew(isStranded) ?: return
            attempt += RenewalSchedule.stepOf(failure)
            val current = validity()
            val remaining = current.notAfter - clock.now()
            report.failed(failure = failure, attempt = attempt, remaining = remaining)
            val isExpired = !remaining.isPositive()
            if (isExpired && !isExpiryReported) report.expired(current)
            isExpiryReported = isExpiryReported || isExpired
            isStranded = isExpired || failure == EnrollmentFailure.Denied
            delay(RenewalSchedule.backoff(attempt, remaining, entropy.nextFraction()))
        }
    }

    /**
     * Tries once.
     *
     * @param isStranded whether the current certificate can no longer renew itself, so that the attempt recovers.
     * @return why the attempt failed, or `null` when it succeeded.
     * @since 1.0.0
     */
    public suspend fun renew(isStranded: Boolean = false): EnrollmentFailure? {
        val unreachable: Outcome<T, EnrollmentFailure> = Outcome.Failure(EnrollmentFailure.Unreachable)
        val attempt = recovering?.takeIf { isStranded } ?: renewing
        val outcome = attempted { attempt() }.getOrNull() ?: unreachable
        outcome.getOrNull()?.let { renewed ->
            rotate(renewed)
            report.renewed(validity())
        }
        return outcome.failureOrNull()
    }
}
