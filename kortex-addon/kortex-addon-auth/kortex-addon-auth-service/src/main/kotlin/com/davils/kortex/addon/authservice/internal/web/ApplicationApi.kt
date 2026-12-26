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
import com.davils.kortex.addon.authservice.api.model.AuthApplication
import com.davils.kortex.addon.authservice.api.model.AuthApplicationList
import com.davils.kortex.addon.authservice.api.model.AuthAuthorizationAnswer
import com.davils.kortex.addon.authservice.api.model.AuthAuthorizationDecision
import com.davils.kortex.addon.authservice.api.model.AuthAuthorizationDescription
import com.davils.kortex.addon.authservice.api.model.AuthAuthorizationStep
import com.davils.kortex.addon.authservice.api.model.AuthAuthorizationToken
import com.davils.kortex.addon.authservice.api.operation.AuthCancelAuthorizationResponse
import com.davils.kortex.addon.authservice.api.operation.AuthDecideAuthorizationResponse
import com.davils.kortex.addon.authservice.api.operation.AuthDescribeAuthorizationResponse
import com.davils.kortex.addon.authservice.api.operation.AuthListApplicationsResponse
import com.davils.kortex.addon.authservice.api.operation.AuthRemoveApplicationResponse
import com.davils.kortex.addon.authservice.api.server.AuthApplicationService
import com.davils.kortex.addon.authservice.internal.authorization.Decision
import com.davils.kortex.addon.authservice.internal.authorization.Need
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.krypt.core.SecretText

internal class ApplicationApi : AuthApplicationService {
    private val describeAuthorizationRefusals: Refusals<AuthDescribeAuthorizationResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Forbidden to AuthDescribeAuthorizationResponse::Forbidden,
            RefusalKind.Missing to AuthDescribeAuthorizationResponse::NotFound,
        ),
        unavailable = AuthDescribeAuthorizationResponse::ServiceUnavailable,
    )

    private val decideAuthorizationRefusals: Refusals<AuthDecideAuthorizationResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthDecideAuthorizationResponse::Unauthorized,
            RefusalKind.Forbidden to AuthDecideAuthorizationResponse::Forbidden,
            RefusalKind.Missing to AuthDecideAuthorizationResponse::NotFound,
        ),
        unavailable = AuthDecideAuthorizationResponse::ServiceUnavailable,
    )

    private val cancelAuthorizationRefusals: Refusals<AuthCancelAuthorizationResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Forbidden to AuthCancelAuthorizationResponse::Forbidden,
            RefusalKind.Missing to AuthCancelAuthorizationResponse::NotFound,
        ),
        unavailable = AuthCancelAuthorizationResponse::ServiceUnavailable,
    )

    private val listApplicationsRefusals: Refusals<AuthListApplicationsResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthListApplicationsResponse::Unauthorized,
            RefusalKind.Missing to AuthListApplicationsResponse::NotFound,
        ),
        unavailable = AuthListApplicationsResponse::ServiceUnavailable,
    )

    private val removeApplicationRefusals: Refusals<AuthRemoveApplicationResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthRemoveApplicationResponse::Unauthorized,
            RefusalKind.Forbidden to AuthRemoveApplicationResponse::Forbidden,
            RefusalKind.Missing to AuthRemoveApplicationResponse::NotFound,
        ),
        unavailable = AuthRemoveApplicationResponse::ServiceUnavailable,
    )

    override suspend fun describeAuthorization(
        tenant: String,
        body: AuthAuthorizationToken,
    ): AuthDescribeAuthorizationResponse = describeAuthorizationRefusals.answer { _, desk ->
        val described = desk.authorizing.describe(SecretText.of(body.token))
        described.mapFailure { Refusal.unavailable }.flatMap { pending ->
            val answer = pending?.let { found ->
                AuthAuthorizationDescription(
                    application = found.client.id,
                    name = found.client.name,
                    isTrusted = found.client.isTrusted,
                    scopes = found.request.scopes.toList(),
                    audiences = found.request.audiences.toList(),
                    loginHint = found.request.loginHint,
                    expiresAt = found.createdAt + desk.rules.tokens.pending,
                )
            }
            answer?.let { found -> Outcome.Success(AuthDescribeAuthorizationResponse.Ok(found)) }
                ?: Outcome.Failure(Refusal.unknown)
        }
    }

    override suspend fun decideAuthorization(
        tenant: String,
        body: AuthAuthorizationDecision,
    ): AuthDecideAuthorizationResponse = decideAuthorizationRefusals.answer { visit, desk ->
        val decided = desk.authorizing.decide(
            session = visit.session(),
            token = SecretText.of(body.token),
            isAllowed = body.isAllowed == true,
            origin = visit.origin,
        )
        answerOf(decided).map { answer -> AuthDecideAuthorizationResponse.Ok(answer) }
    }

    override suspend fun cancelAuthorization(
        tenant: String,
        body: AuthAuthorizationToken,
    ): AuthCancelAuthorizationResponse = cancelAuthorizationRefusals.answer { _, desk ->
        val cancelled = desk.authorizing.cancel(SecretText.of(body.token))
        answerOf(cancelled).map { answer -> AuthCancelAuthorizationResponse.Ok(answer) }
    }

    override suspend fun listApplications(tenant: String): AuthListApplicationsResponse =
        listApplicationsRefusals.answer { visit, desk ->
            val listed = desk.applications.list(visit.session().account)
            listed.mapFailure { Refusal.unavailable }.map { applications ->
                val answers = applications.map { found ->
                    AuthApplication(id = found.id, name = found.name, scopes = found.scopes, since = found.since)
                }
                AuthListApplicationsResponse.Ok(AuthApplicationList(answers))
            }
        }

    override suspend fun removeApplication(tenant: String, application: String): AuthRemoveApplicationResponse =
        removeApplicationRefusals.answer { visit, desk ->
            val session = visit.session()
            val removed = desk.applications.remove(session = session, client = application, origin = visit.origin)
            removed.mapFailure { Refusal.unavailable }.flatMap { isRemoved ->
                Outcome.Success(AuthRemoveApplicationResponse.NoContent).takeIf { isRemoved }
                    ?: Outcome.Failure(Refusal.unknown)
            }
        }

    private fun answerOf(decided: Outcome<Decision, DatabaseFailure>): Outcome<AuthAuthorizationAnswer, Refusal> =
        decided.mapFailure { Refusal.unavailable }.flatMap { decision ->
            when (decision) {
                is Decision.Redirected -> Outcome.Success(redirected(decision.location))
                is Decision.Needed -> Outcome.Success(AuthAuthorizationAnswer(step = stepOf(decision.need)))
                Decision.Unknown -> Outcome.Failure(Refusal.unknown)
            }
        }

    private fun redirected(location: String): AuthAuthorizationAnswer =
        AuthAuthorizationAnswer(step = AuthAuthorizationStep.REDIRECT, location = location)

    private fun stepOf(need: Need): AuthAuthorizationStep = when (need) {
        Need.Login -> AuthAuthorizationStep.LOGIN
        Need.Factor -> AuthAuthorizationStep.FACTOR
        Need.Consent -> AuthAuthorizationStep.CONSENT
    }
}
