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
import com.davils.kortex.addon.authservice.api.model.AuthPasswordProof
import com.davils.kortex.addon.authservice.api.operation.AuthBeginProofResponse
import com.davils.kortex.addon.authservice.api.operation.AuthProveWithFactorResponse
import com.davils.kortex.addon.authservice.api.operation.AuthProveWithPasswordResponse
import com.davils.kortex.addon.authservice.api.server.AuthProofService
import com.davils.kortex.addon.authservice.internal.login.StepUpResult
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.krypt.core.SecretText

internal class ProofApi : AuthProofService {
    private val beginProofRefusals: Refusals<AuthBeginProofResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthBeginProofResponse::Unauthorized,
            RefusalKind.Forbidden to AuthBeginProofResponse::Forbidden,
            RefusalKind.Missing to AuthBeginProofResponse::NotFound,
        ),
        unavailable = AuthBeginProofResponse::ServiceUnavailable,
    )

    private val proveWithFactorRefusals: Refusals<AuthProveWithFactorResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthProveWithFactorResponse::BadRequest,
            RefusalKind.Refused to AuthProveWithFactorResponse::Unauthorized,
            RefusalKind.Forbidden to AuthProveWithFactorResponse::Forbidden,
            RefusalKind.Missing to AuthProveWithFactorResponse::NotFound,
        ),
        unavailable = AuthProveWithFactorResponse::ServiceUnavailable,
        throttled = AuthProveWithFactorResponse::TooManyRequests,
    )

    private val proveWithPasswordRefusals: Refusals<AuthProveWithPasswordResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Invalid to AuthProveWithPasswordResponse::BadRequest,
            RefusalKind.Refused to AuthProveWithPasswordResponse::Unauthorized,
            RefusalKind.Forbidden to AuthProveWithPasswordResponse::Forbidden,
            RefusalKind.Missing to AuthProveWithPasswordResponse::NotFound,
        ),
        unavailable = AuthProveWithPasswordResponse::ServiceUnavailable,
        throttled = AuthProveWithPasswordResponse::TooManyRequests,
    )

    override suspend fun beginProof(tenant: String): AuthBeginProofResponse = beginProofRefusals.answer { visit, desk ->
        val begun = desk.stepUps.begin(tenant = desk.tenant.id, session = visit.session(), origin = visit.origin)
        val answers = LoginAnswers(desk.rules.login)
        begun.mapFailure { Refusal.unavailable }.map { needed -> AuthBeginProofResponse.Ok(answers.needed(needed)) }
    }

    override suspend fun proveWithFactor(tenant: String, body: AuthFactorRequest): AuthProveWithFactorResponse =
        proveWithFactorRefusals.answer { visit, desk ->
            proven(visit = visit, desk = desk, body = body).map { AuthProveWithFactorResponse.NoContent }
        }

    override suspend fun proveWithPassword(tenant: String, body: AuthPasswordProof): AuthProveWithPasswordResponse =
        proveWithPasswordRefusals.answer { visit, desk ->
            val proven = desk.stepUps.confirmPassword(
                tenant = desk.tenant.id,
                session = visit.session(),
                password = SecretText.of(body.password),
                origin = visit.origin,
            )
            done(proven).map { AuthProveWithPasswordResponse.NoContent }
        }

    private suspend fun proven(visit: Visit, desk: Desk, body: AuthFactorRequest): Outcome<Unit, Refusal> {
        val factor = PasskeyForms.factorOf(body) ?: return Outcome.Failure(Refusal.malformed)
        val proven = desk.stepUps.confirm(
            tenant = desk.tenant.id,
            session = visit.session(),
            token = SecretText.of(body.attempt),
            factor = factor,
            origin = visit.origin,
        )
        return done(proven)
    }

    private fun done(outcome: Outcome<StepUpResult, DatabaseFailure>): Outcome<Unit, Refusal> =
        outcome.mapFailure { Refusal.unavailable }.flatMap { result ->
            when (result) {
                is StepUpResult.Raised -> Outcome.Success(Unit)
                is StepUpResult.Throttled -> Outcome.Failure(Refusal.throttled(result.until))
                StepUpResult.Refused -> Outcome.Failure(Refusal.refused)
                StepUpResult.Overloaded -> Outcome.Failure(Refusal.unavailable)
            }
        }
}
