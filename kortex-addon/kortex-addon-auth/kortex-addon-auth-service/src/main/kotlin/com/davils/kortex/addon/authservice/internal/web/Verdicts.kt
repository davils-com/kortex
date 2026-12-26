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
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.api.oauth.model.OAuthError
import com.davils.kortex.addon.authservice.internal.oauth.OAuthErrorCode
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault

private const val CHALLENGE: String = "Basic realm=\"clients\""

internal class Verdicts<R>(
    private val missing: (OAuthError) -> R,
    private val unavailable: (OAuthError) -> R,
    private val refused: (OAuthError) -> R = unavailable,
    private val unproven: ((OAuthError, String) -> R)? = null,
) {
    suspend fun answer(block: suspend (Inquiry, Desk) -> Outcome<R, OAuthFault>): R {
        val inquiry = currentInquiry()
        inquiry.isRead = true
        val opened = inquiry.desk.mapFailure(::faultOf)
        val outcome = opened.flatMap { desk -> block(inquiry, desk) }
        return when (outcome) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> toldOf(outcome.failure)
        }
    }

    private fun faultOf(refusal: Refusal): OAuthFault =
        unknown.takeIf { refusal.kind == RefusalKind.Missing } ?: OAuthFault.unavailable

    private fun toldOf(fault: OAuthFault): R {
        val error = errorOf(fault)
        val isUnproven = fault.code == OAuthErrorCode.InvalidClient
        if (unproven != null && isUnproven) return unproven(error, CHALLENGE)
        val answer = missing.takeIf { fault === unknown } ?: unavailable.takeIf { fault === OAuthFault.unavailable }
        return (answer ?: refused)(error)
    }

    companion object {
        private val unknown: OAuthFault = OAuthFault.request("There is no such tenant")

        fun errorOf(fault: OAuthFault): OAuthError =
            OAuthError(error = fault.code.code, errorDescription = fault.description)
    }
}
