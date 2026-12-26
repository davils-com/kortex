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
import com.davils.kortex.network.enrollment.TrustAnchors
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.TimeSource

private const val SPREAD: Double = 0.2
private const val LEAST: Double = 0.9

internal class BundleRefresh(
    private val fetch: suspend () -> Outcome<TrustAnchors, EnrollmentFailure>,
    private val apply: (TrustAnchors) -> Boolean,
    private val interval: Duration,
    private val entropy: Entropy,
    timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    report: (EnrollmentFailure) -> Unit = {},
) {
    private val failures: Throttled<EnrollmentFailure> = Throttled(timeSource, report)

    suspend fun run(): Nothing {
        while (true) {
            delay(pause())
            refresh()
        }
    }

    fun pause(): Duration = interval * (LEAST + SPREAD * entropy.nextFraction())

    suspend fun refresh() {
        val fetched = attempted { fetch() }.getOrNull() ?: Outcome.Failure(EnrollmentFailure.Unreachable)
        val isTaken = fetched.getOrNull()?.let { anchors -> attempted { apply(anchors) }.getOrNull() == true }
        val refused = EnrollmentFailure.Unusable.takeIf { isTaken == false }
        val failure = fetched.failureOrNull() ?: refused
        failure?.let(failures::noted) ?: failures.cleared()
    }
}
