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

package com.davils.kortex.example.agent

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.network.enrollment.EnrollmentFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest

private const val ATTEMPTS: Int = 5

private suspend fun attemptsUntil(attempts: Int, failures: List<EnrollmentFailure>): Pair<Int, EnrollmentFailure?> {
    var made = 0
    val outcome = awaited(attempts) {
        val failure = failures[made.coerceAtMost(failures.lastIndex)]
        made += 1
        Outcome.Failure(failure)
    }
    return made to outcome.failureOrNull()
}

class CredentialsTest : FunSpec({
    context("the enrollment of an agent") {
        test("waits for an authority that is not there yet, but not forever") {
            runTest {
                attemptsUntil(attempts = ATTEMPTS, failures = listOf(EnrollmentFailure.Unreachable)) shouldBe
                    (ATTEMPTS to EnrollmentFailure.Unreachable)
            }
        }

        test("ends at once when the authority refuses the token") {
            runTest {
                val failures = listOf(EnrollmentFailure.Unavailable, EnrollmentFailure.Refused)
                attemptsUntil(attempts = ATTEMPTS, failures = failures) shouldBe (2 to EnrollmentFailure.Refused)
            }
        }
    }
})
