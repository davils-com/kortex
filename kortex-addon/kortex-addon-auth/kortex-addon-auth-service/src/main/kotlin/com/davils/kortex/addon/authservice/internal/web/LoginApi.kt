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
import com.davils.kortex.addon.authservice.api.model.AuthFactorRequest
import com.davils.kortex.addon.authservice.api.model.AuthFirstPasskeyConfirmation
import com.davils.kortex.addon.authservice.api.model.AuthFirstPasskeyRequest
import com.davils.kortex.addon.authservice.api.model.AuthFirstTotpConfirmation
import com.davils.kortex.addon.authservice.api.model.AuthFirstTotpRequest
import com.davils.kortex.addon.authservice.api.model.AuthLoginAnswer
import com.davils.kortex.addon.authservice.api.model.AuthLoginRequest
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyConfirmation
import com.davils.kortex.addon.authservice.api.operation.AuthConfirmFirstPasskeyResponse
import com.davils.kortex.addon.authservice.api.operation.AuthConfirmFirstTotpResponse
import com.davils.kortex.addon.authservice.api.operation.AuthConfirmSignInResponse
import com.davils.kortex.addon.authservice.api.operation.AuthOfferFirstPasskeyResponse
import com.davils.kortex.addon.authservice.api.operation.AuthOfferFirstTotpResponse
import com.davils.kortex.addon.authservice.api.operation.AuthSignInResponse
import com.davils.kortex.addon.authservice.api.operation.AuthSignInWithPasskeyResponse
import com.davils.kortex.addon.authservice.api.server.AuthLoginService
import com.davils.kortex.addon.authservice.internal.enrollment.Holder
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.krypt.core.SecretText

internal class LoginApi : AuthLoginService {
    private val signInRefusals: Refusals<AuthSignInResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthSignInResponse::BadRequest,
            RefusalKind.Refused to AuthSignInResponse::Unauthorized,
            RefusalKind.Forbidden to AuthSignInResponse::Forbidden,
            RefusalKind.Missing to AuthSignInResponse::NotFound,
        ),
        unavailable = AuthSignInResponse::ServiceUnavailable,
        throttled = AuthSignInResponse::TooManyRequests,
    )

    private val signInWithPasskeyRefusals: Refusals<AuthSignInWithPasskeyResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Forbidden to AuthSignInWithPasskeyResponse::Forbidden,
            RefusalKind.Missing to AuthSignInWithPasskeyResponse::NotFound,
        ),
        unavailable = AuthSignInWithPasskeyResponse::ServiceUnavailable,
        throttled = AuthSignInWithPasskeyResponse::TooManyRequests,
    )

    private val confirmSignInRefusals: Refusals<AuthConfirmSignInResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthConfirmSignInResponse::BadRequest,
            RefusalKind.Refused to AuthConfirmSignInResponse::Unauthorized,
            RefusalKind.Forbidden to AuthConfirmSignInResponse::Forbidden,
            RefusalKind.Missing to AuthConfirmSignInResponse::NotFound,
        ),
        unavailable = AuthConfirmSignInResponse::ServiceUnavailable,
        throttled = AuthConfirmSignInResponse::TooManyRequests,
    )

    private val offerFirstTotpRefusals: Refusals<AuthOfferFirstTotpResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthOfferFirstTotpResponse::BadRequest,
            RefusalKind.Refused to AuthOfferFirstTotpResponse::Unauthorized,
            RefusalKind.Forbidden to AuthOfferFirstTotpResponse::Forbidden,
            RefusalKind.Missing to AuthOfferFirstTotpResponse::NotFound,
            RefusalKind.Conflict to AuthOfferFirstTotpResponse::Conflict,
        ),
        unavailable = AuthOfferFirstTotpResponse::ServiceUnavailable,
        throttled = AuthOfferFirstTotpResponse::TooManyRequests,
    )

    private val confirmFirstTotpRefusals: Refusals<AuthConfirmFirstTotpResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthConfirmFirstTotpResponse::BadRequest,
            RefusalKind.Refused to AuthConfirmFirstTotpResponse::Unauthorized,
            RefusalKind.Forbidden to AuthConfirmFirstTotpResponse::Forbidden,
            RefusalKind.Missing to AuthConfirmFirstTotpResponse::NotFound,
            RefusalKind.Conflict to AuthConfirmFirstTotpResponse::Conflict,
        ),
        unavailable = AuthConfirmFirstTotpResponse::ServiceUnavailable,
        throttled = AuthConfirmFirstTotpResponse::TooManyRequests,
    )

    private val offerFirstPasskeyRefusals: Refusals<AuthOfferFirstPasskeyResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthOfferFirstPasskeyResponse::BadRequest,
            RefusalKind.Refused to AuthOfferFirstPasskeyResponse::Unauthorized,
            RefusalKind.Forbidden to AuthOfferFirstPasskeyResponse::Forbidden,
            RefusalKind.Missing to AuthOfferFirstPasskeyResponse::NotFound,
            RefusalKind.Conflict to AuthOfferFirstPasskeyResponse::Conflict,
        ),
        unavailable = AuthOfferFirstPasskeyResponse::ServiceUnavailable,
        throttled = AuthOfferFirstPasskeyResponse::TooManyRequests,
    )

    private val confirmFirstPasskeyRefusals: Refusals<AuthConfirmFirstPasskeyResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthConfirmFirstPasskeyResponse::BadRequest,
            RefusalKind.Refused to AuthConfirmFirstPasskeyResponse::Unauthorized,
            RefusalKind.Forbidden to AuthConfirmFirstPasskeyResponse::Forbidden,
            RefusalKind.Missing to AuthConfirmFirstPasskeyResponse::NotFound,
            RefusalKind.Conflict to AuthConfirmFirstPasskeyResponse::Conflict,
        ),
        unavailable = AuthConfirmFirstPasskeyResponse::ServiceUnavailable,
        throttled = AuthConfirmFirstPasskeyResponse::TooManyRequests,
    )

    override suspend fun signIn(tenant: String, body: AuthLoginRequest): AuthSignInResponse =
        signInRefusals.answer { visit, desk ->
            val outcome = desk.logins.start(
                tenant = desk.tenant.id,
                name = body.name,
                password = SecretText.of(body.password),
                origin = visit.origin,
            )
            answered(visit, desk, outcome).map(AuthSignInResponse::Ok)
        }

    override suspend fun signInWithPasskey(tenant: String): AuthSignInWithPasskeyResponse =
        signInWithPasskeyRefusals.answer { visit, desk ->
            val outcome = desk.logins.startWithPasskey(desk.tenant.id, visit.origin)
            answered(visit, desk, outcome).map(AuthSignInWithPasskeyResponse::Ok)
        }

    override suspend fun confirmSignIn(tenant: String, body: AuthFactorRequest): AuthConfirmSignInResponse =
        confirmSignInRefusals.answer { visit, desk ->
            confirmed(visit = visit, desk = desk, body = body).map(AuthConfirmSignInResponse::Ok)
        }

    override suspend fun offerFirstTotp(tenant: String, body: AuthFirstTotpRequest): AuthOfferFirstTotpResponse =
        offerFirstTotpRefusals.answer { visit, desk ->
            val enrolling = Enrolling(visit, desk)
            enrolling.offerTotp(pending(body.attempt), body.label).map(AuthOfferFirstTotpResponse::Ok)
        }

    override suspend fun confirmFirstTotp(
        tenant: String,
        body: AuthFirstTotpConfirmation,
    ): AuthConfirmFirstTotpResponse = confirmFirstTotpRefusals.answer { visit, desk ->
        val enrolling = Enrolling(visit, desk)
        enrolling.confirmTotp(pending(body.attempt), body.code).map(AuthConfirmFirstTotpResponse::Ok)
    }

    override suspend fun offerFirstPasskey(
        tenant: String,
        body: AuthFirstPasskeyRequest,
    ): AuthOfferFirstPasskeyResponse = offerFirstPasskeyRefusals.answer { visit, desk ->
        val enrolling = Enrolling(visit, desk)
        enrolling.offerPasskey(pending(body.attempt)).map(AuthOfferFirstPasskeyResponse::Ok)
    }

    override suspend fun confirmFirstPasskey(
        tenant: String,
        body: AuthFirstPasskeyConfirmation,
    ): AuthConfirmFirstPasskeyResponse = confirmFirstPasskeyRefusals.answer { visit, desk ->
        val sent = AuthPasskeyConfirmation(offer = body.offer, label = body.label, passkey = body.passkey)
        val enrolling = Enrolling(visit, desk)
        enrolling.confirmPasskey(pending(body.attempt), sent).map(AuthConfirmFirstPasskeyResponse::Ok)
    }

    private fun pending(attempt: String): Holder.Pending = Holder.Pending(SecretText.of(attempt))

    private suspend fun confirmed(
        visit: Visit,
        desk: Desk,
        body: AuthFactorRequest,
    ): Outcome<AuthLoginAnswer, Refusal> {
        val factor = PasskeyForms.factorOf(body) ?: return Outcome.Failure(Refusal.malformed)
        val outcome = desk.logins.confirm(
            tenant = desk.tenant.id,
            token = SecretText.of(body.attempt),
            factor = factor,
            origin = visit.origin,
        )
        return answered(visit, desk, outcome)
    }

    private fun answered(
        visit: Visit,
        desk: Desk,
        outcome: Outcome<LoginResult, DatabaseFailure>,
    ): Outcome<AuthLoginAnswer, Refusal> {
        val answers = LoginAnswers(desk.rules.login)
        return outcome.mapFailure { Refusal.unavailable }.flatMap { result -> answers.of(visit, result) }
    }
}
