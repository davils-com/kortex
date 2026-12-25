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

package com.davils.kortex.network.enrollment.renewal.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.random.Entropy
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.renewal.Renewal
import com.davils.kortex.network.enrollment.renewal.Validity
import kotlin.time.Clock

private val lowest: Entropy = Entropy { 0L }

internal class Attempts(
    private val validity: Validity,
    vararg answers: () -> Outcome<String, EnrollmentFailure>,
    private val clock: Clock = fixed,
) {
    private val queue: ArrayDeque<() -> Outcome<String, EnrollmentFailure>> = ArrayDeque(answers.toList())
    val rotated: MutableList<String> = mutableListOf()
    val report: RecordedReport = RecordedReport()

    fun renewal(
        recovering: (suspend () -> Outcome<String, EnrollmentFailure>)? = null,
        entropy: Entropy = lowest,
        rotate: (String) -> Unit = { renewed -> rotated += renewed },
    ): Renewal<String> = Renewal(
        renewing = { queue.removeFirst().invoke() },
        validity = { validity },
        rotate = rotate,
        recovering = recovering,
        clock = clock,
        entropy = entropy,
        report = report,
    )
}
