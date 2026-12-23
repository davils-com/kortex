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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.agent.MeshCredentials
import com.davils.kortex.core.launch.Settings
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.EnrollmentSection
import com.davils.kortex.network.enrollment.enroll
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val ATTEMPTS: Int = 30
private val pause: Duration = 1.seconds
private val passing: Set<EnrollmentFailure> = setOf(EnrollmentFailure.Unreachable, EnrollmentFailure.Unavailable)

internal suspend fun credentials(settings: Settings): MeshCredentials {
    val crypto = settings.materials.crypto
    val outcome = awaited(ATTEMPTS) { enroll(crypto) { settings[EnrollmentSection].applyTo(this) } }
    val enrolled = checkNotNull(outcome.getOrNull()) { "The authority did not enroll the service: $outcome" }
    return MeshCredentials.of(crypto = crypto, enrolled = enrolled)
}

internal suspend fun awaited(
    attempts: Int,
    attempt: suspend () -> Outcome<Enrolled, EnrollmentFailure>,
): Outcome<Enrolled, EnrollmentFailure> {
    var outcome = attempt()
    var left = attempts - 1
    while (left > 0 && outcome.failureOrNull() in passing) {
        delay(pause)
        outcome = attempt()
        left -= 1
    }
    return outcome
}
