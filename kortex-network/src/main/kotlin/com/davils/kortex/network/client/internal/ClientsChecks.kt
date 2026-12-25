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

package com.davils.kortex.network.client.internal

import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.network.client.ClientsBuilder
import com.davils.kortex.network.client.ViolationCodes
import kotlin.reflect.KProperty0
import kotlin.time.Duration

private const val FAILURES_MESSAGE: String = "must be between 1 and ${ClientsBuilder.MAX_FAILURES}"
private const val EJECTION_MESSAGE: String = "must be positive and at most ten minutes"

internal fun ValidationScope.checkEjection(failures: KProperty0<Int>, ejection: KProperty0<Duration>) {
    val areFailuresFitting = failures.get() in 1..ClientsBuilder.MAX_FAILURES
    if (!areFailuresFitting) fail(failures, FAILURES_MESSAGE, ViolationCodes.OUT_OF_RANGE)
    val duration = ejection.get()
    val isEjectionFitting = duration.isPositive() && duration <= ClientsBuilder.MAX_EJECTION
    if (!isEjectionFitting) fail(ejection, EJECTION_MESSAGE, ViolationCodes.OUT_OF_RANGE)
}
