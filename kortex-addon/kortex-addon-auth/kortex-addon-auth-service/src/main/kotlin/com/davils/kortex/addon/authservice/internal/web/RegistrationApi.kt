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
import com.davils.kortex.addon.authservice.Presence
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.api.model.AuthAccountState
import com.davils.kortex.addon.authservice.api.model.AuthFieldForm
import com.davils.kortex.addon.authservice.api.model.AuthIdentifierForm
import com.davils.kortex.addon.authservice.api.model.AuthPasswordForm
import com.davils.kortex.addon.authservice.api.model.AuthRegistrationAnswer
import com.davils.kortex.addon.authservice.api.model.AuthRegistrationForm
import com.davils.kortex.addon.authservice.api.model.AuthRegistrationRequest
import com.davils.kortex.addon.authservice.api.model.AuthVerificationRequest
import com.davils.kortex.addon.authservice.api.operation.AuthDescribeRegistrationResponse
import com.davils.kortex.addon.authservice.api.operation.AuthRegisterResponse
import com.davils.kortex.addon.authservice.api.operation.AuthVerifyRegistrationResponse
import com.davils.kortex.addon.authservice.api.server.AuthRegistrationService
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRequest
import com.davils.kortex.addon.authservice.internal.registration.RegistrationResult
import com.davils.kortex.addon.authservice.internal.registration.VerificationResult
import com.davils.krypt.core.SecretText

internal class RegistrationApi : AuthRegistrationService {
    private val describeRegistrationRefusals: Refusals<AuthDescribeRegistrationResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Missing to AuthDescribeRegistrationResponse::NotFound,
        ),
        unavailable = AuthDescribeRegistrationResponse::ServiceUnavailable,
    )

    private val registerRefusals: Refusals<AuthRegisterResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthRegisterResponse::BadRequest,
            RefusalKind.Forbidden to AuthRegisterResponse::Forbidden,
            RefusalKind.Missing to AuthRegisterResponse::NotFound,
        ),
        unavailable = AuthRegisterResponse::ServiceUnavailable,
        throttled = AuthRegisterResponse::TooManyRequests,
    )

    private val verifyRegistrationRefusals: Refusals<AuthVerifyRegistrationResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthVerifyRegistrationResponse::BadRequest,
            RefusalKind.Refused to AuthVerifyRegistrationResponse::Unauthorized,
            RefusalKind.Forbidden to AuthVerifyRegistrationResponse::Forbidden,
            RefusalKind.Missing to AuthVerifyRegistrationResponse::NotFound,
        ),
        unavailable = AuthVerifyRegistrationResponse::ServiceUnavailable,
        throttled = AuthVerifyRegistrationResponse::TooManyRequests,
    )

    override suspend fun describeRegistration(tenant: String): AuthDescribeRegistrationResponse =
        describeRegistrationRefusals.answer { _, desk ->
            val rules = desk.rules
            val form = AuthRegistrationForm(
                mode = Wire.mode(rules.registration.mode),
                identifiers = identifiersOf(rules.registration.identifiers),
                fields = rules.registration.fields.map(::field),
                password = AuthPasswordForm(
                    minimumLength = rules.password.minimumLength,
                    maximumLength = rules.password.maximumLength,
                ),
            )
            Outcome.Success(AuthDescribeRegistrationResponse.Ok(form))
        }

    override suspend fun register(tenant: String, body: AuthRegistrationRequest): AuthRegisterResponse =
        registerRefusals.answer { visit, desk ->
            val identifiers = listOfNotNull(
                body.username?.let { name -> IdentifierKind.Username to name },
                body.email?.let { address -> IdentifierKind.Email to address },
                body.phone?.let { number -> IdentifierKind.Phone to number },
            )
            val request = RegistrationRequest(
                identifiers = identifiers.toMap(),
                password = SecretText.of(body.password),
                fields = body.fields.orEmpty(),
                invitation = body.invitation?.let { token -> SecretText.of(token) },
                tenant = desk.tenant.slug,
            )
            val registered = desk.registrations.register(
                tenant = desk.tenant.id,
                request = request,
                origin = visit.origin,
            )
            val answer = registered.mapFailure { Refusal.unavailable }.flatMap(::answerOf)
            answer.map(AuthRegisterResponse::Accepted)
        }

    override suspend fun verifyRegistration(
        tenant: String,
        body: AuthVerificationRequest,
    ): AuthVerifyRegistrationResponse = verifyRegistrationRefusals.answer { visit, desk ->
        val verified = desk.registrations.verify(
            tenant = desk.tenant.id,
            token = SecretText.of(body.token),
            password = SecretText.of(body.password),
            origin = visit.origin,
        )
        val answer = verified.mapFailure { Refusal.unavailable }.flatMap(::answerOf)
        answer.map(AuthVerifyRegistrationResponse::Ok)
    }

    private fun identifiersOf(asked: Map<IdentifierKind, Presence>): List<AuthIdentifierForm> =
        asked.mapNotNull { (kind, presence) -> identifier(kind, presence) }

    private fun identifier(kind: IdentifierKind, presence: Presence): AuthIdentifierForm? {
        val form = AuthIdentifierForm(kind = Wire.identifierKind(kind), isRequired = presence == Presence.Required)
        return form.takeIf { presence != Presence.Off }
    }

    private fun field(field: RegistrationField): AuthFieldForm = AuthFieldForm(
        name = field.name,
        kind = Wire.fieldKind(field.kind),
        isRequired = field.isRequired,
        least = field.least,
        most = field.most,
        options = field.options.takeIf { options -> options.isNotEmpty() },
        version = field.version,
    )

    private fun answerOf(result: RegistrationResult): Outcome<AuthRegistrationAnswer, Refusal> = when (result) {
        is RegistrationResult.Created -> Outcome.Success(AuthRegistrationAnswer(Wire.state(result.state)))
        RegistrationResult.MessageSent -> Outcome.Success(AuthRegistrationAnswer(AuthAccountState.UNVERIFIED))
        is RegistrationResult.Invalid -> Outcome.Failure(Refusal.invalid(result.password, result.fields))
        is RegistrationResult.Throttled -> Outcome.Failure(Refusal.throttled(result.until))
        RegistrationResult.NotAllowed -> Outcome.Failure(Refusal.notAllowed)
        RegistrationResult.Overloaded -> Outcome.Failure(Refusal.unavailable)
    }

    private fun answerOf(result: VerificationResult): Outcome<AuthRegistrationAnswer, Refusal> = when (result) {
        is VerificationResult.Verified -> Outcome.Success(AuthRegistrationAnswer(Wire.state(result.state)))
        is VerificationResult.Throttled -> Outcome.Failure(Refusal.throttled(result.until))
        VerificationResult.Refused -> Outcome.Failure(Refusal.refused)
        VerificationResult.Overloaded -> Outcome.Failure(Refusal.unavailable)
    }
}
