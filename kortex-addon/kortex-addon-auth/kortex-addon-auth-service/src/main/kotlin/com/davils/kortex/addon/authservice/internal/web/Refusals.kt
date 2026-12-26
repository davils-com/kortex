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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kortex.addon.authservice.api.model.AuthError

internal class Refusals<R>(
    private val answers: Map<RefusalKind, (AuthError) -> R>,
    private val unavailable: (AuthError) -> R,
    private val throttled: ((AuthError, Int) -> R)? = null,
) {
    suspend fun answer(block: suspend (Visit, Desk) -> Outcome<R, Refusal>): R {
        val visit = currentVisit()
        val outcome = visit.desk.flatMap { desk -> block(visit, desk) }
        return when (outcome) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> refused(outcome.failure, visit)
        }
    }

    private fun refused(refusal: Refusal, visit: Visit): R {
        val pause = refusal.until?.let { until -> (until - visit.at).inWholeSeconds + 1 } ?: 1
        val seconds = pause.coerceIn(minimumValue = 1, maximumValue = Int.MAX_VALUE.toLong())
        val isThrottled = refusal.kind == RefusalKind.Throttled
        if (throttled != null && isThrottled) return throttled(refusal.error, seconds.toInt())
        return (answers[refusal.kind] ?: unavailable)(refusal.error)
    }
}
