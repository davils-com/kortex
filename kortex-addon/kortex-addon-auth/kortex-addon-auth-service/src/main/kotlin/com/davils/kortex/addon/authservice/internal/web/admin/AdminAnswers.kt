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

package com.davils.kortex.addon.authservice.internal.web.admin

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.api.admin.model.AdminError
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import com.davils.kortex.addon.authservice.internal.web.Refusal
import com.davils.kortex.addon.authservice.internal.web.RefusalKind
import com.davils.kortex.addon.authservice.internal.web.currentVisit

internal class AdminAnswers<R>(
    invalid: (AdminError) -> R,
    forbidden: (AdminError) -> R,
    missing: (AdminError) -> R,
    unavailable: (AdminError) -> R,
    private val conflict: (AdminError) -> R = invalid,
) {
    private val answers: Map<PermissionProblem, (AdminError) -> R> = mapOf(
        PermissionProblem.Invalid to invalid,
        PermissionProblem.Unknown to missing,
        PermissionProblem.Unavailable to unavailable,
        PermissionProblem.NotAllowed to forbidden,
        PermissionProblem.Weak to forbidden,
        PermissionProblem.Beyond to forbidden,
        PermissionProblem.Own to forbidden,
    )

    suspend fun answer(block: suspend (AdminCall) -> Outcome<R, PermissionRefusal>): R {
        val visit = currentVisit()
        val opened = visit.desk.mapFailure(::refusalOf)
        val outcome = opened.flatMap { desk -> block(AdminCall.of(visit, desk)) }
        return when (outcome) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> told(outcome.failure)
        }
    }

    private fun refusalOf(refusal: Refusal): PermissionRefusal {
        val isMissing = refusal.kind == RefusalKind.Missing
        return PermissionRefusal(
            PermissionProblem.Unknown.takeIf { isMissing } ?: PermissionProblem.Unavailable,
        )
    }

    private fun told(refusal: PermissionRefusal): R {
        val details = refusal.details.takeIf { found -> found.isNotEmpty() }
        val error = AdminError(code = codeOf(refusal.problem), details = details)
        return (answers[refusal.problem] ?: conflict)(error)
    }
}
