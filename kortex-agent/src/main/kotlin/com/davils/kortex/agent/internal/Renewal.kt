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

internal class Renewal<T : Any>(
    private val renewing: suspend () -> Outcome<T, EnrollmentFailure>,
    private val validity: () -> Validity,
    private val rotate: (T) -> Unit,
    private val recovering: (suspend () -> Outcome<T, EnrollmentFailure>)? = null,
    private val clock: Clock,
    private val entropy: Entropy,
    private val report: RenewalReport,
) {
    suspend fun run(): Nothing {
        while (true) {
            delay(untilPlanned())
            renewUntilDone()
        }
    }

    fun untilPlanned(): Duration {
        val planned = RenewalSchedule.plannedAt(validity(), entropy.nextFraction())
        return (planned - clock.now()).coerceAtLeast(Duration.ZERO)
    }

    suspend fun renewUntilDone() {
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

    suspend fun renew(isStranded: Boolean = false): EnrollmentFailure? {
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
