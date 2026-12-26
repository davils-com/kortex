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
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.api.model.AuthPasswordChangeRequest
import com.davils.kortex.addon.authservice.api.model.AuthResetConfirmation
import com.davils.kortex.addon.authservice.api.model.AuthResetRequest
import com.davils.kortex.addon.authservice.api.operation.AuthChangePasswordResponse
import com.davils.kortex.addon.authservice.api.operation.AuthRequestPasswordResetResponse
import com.davils.kortex.addon.authservice.api.operation.AuthResetPasswordResponse
import com.davils.kortex.addon.authservice.api.server.AuthPasswordService
import com.davils.kortex.addon.authservice.internal.password.PasswordChange
import com.davils.kortex.addon.authservice.internal.password.PasswordResult
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.krypt.core.SecretText

internal class PasswordApi : AuthPasswordService {
    private val requestPasswordResetRefusals: Refusals<AuthRequestPasswordResetResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthRequestPasswordResetResponse::BadRequest,
            RefusalKind.Forbidden to AuthRequestPasswordResetResponse::Forbidden,
            RefusalKind.Missing to AuthRequestPasswordResetResponse::NotFound,
        ),
        unavailable = AuthRequestPasswordResetResponse::ServiceUnavailable,
        throttled = AuthRequestPasswordResetResponse::TooManyRequests,
    )

    private val resetPasswordRefusals: Refusals<AuthResetPasswordResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthResetPasswordResponse::BadRequest,
            RefusalKind.Refused to AuthResetPasswordResponse::Unauthorized,
            RefusalKind.Forbidden to AuthResetPasswordResponse::Forbidden,
            RefusalKind.Missing to AuthResetPasswordResponse::NotFound,
        ),
        unavailable = AuthResetPasswordResponse::ServiceUnavailable,
        throttled = AuthResetPasswordResponse::TooManyRequests,
    )

    private val changePasswordRefusals: Refusals<AuthChangePasswordResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthChangePasswordResponse::BadRequest,
            RefusalKind.Refused to AuthChangePasswordResponse::Unauthorized,
            RefusalKind.Forbidden to AuthChangePasswordResponse::Forbidden,
            RefusalKind.Missing to AuthChangePasswordResponse::NotFound,
        ),
        unavailable = AuthChangePasswordResponse::ServiceUnavailable,
        throttled = AuthChangePasswordResponse::TooManyRequests,
    )

    override suspend fun requestPasswordReset(
        tenant: String,
        body: AuthResetRequest,
    ): AuthRequestPasswordResetResponse = requestPasswordResetRefusals.answer { visit, desk ->
        val requested = desk.passwords.request(tenant = desk.tenant.id, email = body.email, origin = visit.origin)
        done(visit, requested).map { AuthRequestPasswordResetResponse.Accepted }
    }

    override suspend fun resetPassword(tenant: String, body: AuthResetConfirmation): AuthResetPasswordResponse =
        resetPasswordRefusals.answer { visit, desk ->
            val reset = desk.passwords.reset(
                tenant = desk.tenant.id,
                token = SecretText.of(body.token),
                password = SecretText.of(body.password),
                origin = visit.origin,
            )
            done(visit, reset).map { AuthResetPasswordResponse.NoContent }
        }

    override suspend fun changePassword(tenant: String, body: AuthPasswordChangeRequest): AuthChangePasswordResponse =
        changePasswordRefusals.answer { visit, desk ->
            val request = PasswordChange(current = SecretText.of(body.current), next = SecretText.of(body.next))
            val changed = desk.passwords.change(
                tenant = desk.tenant.id,
                session = visit.session(),
                request = request,
                origin = visit.origin,
            )
            done(visit, changed).map { AuthChangePasswordResponse.NoContent }
        }

    private fun done(visit: Visit, outcome: Outcome<PasswordResult, DatabaseFailure>): Outcome<Unit, Refusal> =
        outcome.mapFailure { Refusal.unavailable }.flatMap { result ->
            when (result) {
                is PasswordResult.Changed -> Outcome.Success(result.device?.let(visit::remember) ?: Unit)
                PasswordResult.MessageSent -> Outcome.Success(Unit)
                is PasswordResult.Invalid -> Outcome.Failure(Refusal.invalid(result.problems))
                is PasswordResult.Throttled -> Outcome.Failure(Refusal.throttled(result.until))
                PasswordResult.Refused -> Outcome.Failure(Refusal.refused)
                PasswordResult.Overloaded -> Outcome.Failure(Refusal.unavailable)
            }
        }
}
