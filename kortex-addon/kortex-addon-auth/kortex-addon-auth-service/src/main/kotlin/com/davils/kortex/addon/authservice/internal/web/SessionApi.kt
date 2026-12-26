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
import com.davils.kortex.addon.authservice.api.model.AuthSessionList
import com.davils.kortex.addon.authservice.api.operation.AuthEndOtherSessionsResponse
import com.davils.kortex.addon.authservice.api.operation.AuthEndSessionResponse
import com.davils.kortex.addon.authservice.api.operation.AuthListSessionsResponse
import com.davils.kortex.addon.authservice.api.operation.AuthSignOutResponse
import com.davils.kortex.addon.authservice.api.server.AuthSessionService
import kotlin.uuid.Uuid

internal class SessionApi : AuthSessionService {
    private val listSessionsRefusals: Refusals<AuthListSessionsResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthListSessionsResponse::Unauthorized,
            RefusalKind.Missing to AuthListSessionsResponse::NotFound,
        ),
        unavailable = AuthListSessionsResponse::ServiceUnavailable,
    )

    private val endOtherSessionsRefusals: Refusals<AuthEndOtherSessionsResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthEndOtherSessionsResponse::Unauthorized,
            RefusalKind.Forbidden to AuthEndOtherSessionsResponse::Forbidden,
            RefusalKind.Missing to AuthEndOtherSessionsResponse::NotFound,
        ),
        unavailable = AuthEndOtherSessionsResponse::ServiceUnavailable,
    )

    private val endSessionRefusals: Refusals<AuthEndSessionResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthEndSessionResponse::Unauthorized,
            RefusalKind.Forbidden to AuthEndSessionResponse::Forbidden,
            RefusalKind.Missing to AuthEndSessionResponse::NotFound,
        ),
        unavailable = AuthEndSessionResponse::ServiceUnavailable,
    )

    private val signOutRefusals: Refusals<AuthSignOutResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthSignOutResponse::Unauthorized,
            RefusalKind.Forbidden to AuthSignOutResponse::Forbidden,
            RefusalKind.Missing to AuthSignOutResponse::NotFound,
        ),
        unavailable = AuthSignOutResponse::ServiceUnavailable,
    )

    override suspend fun listSessions(tenant: String): AuthListSessionsResponse =
        listSessionsRefusals.answer { visit, desk ->
            val current = visit.session()
            val listed = desk.signOuts.list(tenant = desk.tenant.id, account = current.account)
            listed.mapFailure { Refusal.unavailable }.map { sessions ->
                val answers = sessions.map { found ->
                    SessionAnswers.of(session = found.session, current = current.id, listed = found)
                }
                AuthListSessionsResponse.Ok(AuthSessionList(answers))
            }
        }

    override suspend fun endOtherSessions(tenant: String): AuthEndOtherSessionsResponse =
        endOtherSessionsRefusals.answer { visit, desk ->
            val current = visit.session()
            val ended = desk.signOuts.endOthers(tenant = desk.tenant.id, session = current, origin = visit.origin)
            ended.mapFailure { Refusal.unavailable }.map { AuthEndOtherSessionsResponse.NoContent }
        }

    override suspend fun endSession(tenant: String, session: String): AuthEndSessionResponse =
        endSessionRefusals.answer { visit, desk ->
            val id = Uuid.parseOrNull(session)
            ended(visit = visit, desk = desk, id = id).map { AuthEndSessionResponse.NoContent }
        }

    override suspend fun signOut(tenant: String): AuthSignOutResponse = signOutRefusals.answer { visit, desk ->
        ended(visit = visit, desk = desk, id = visit.session().id).map { AuthSignOutResponse.NoContent }
    }

    private suspend fun ended(visit: Visit, desk: Desk, id: Uuid?): Outcome<Unit, Refusal> {
        val named = id ?: return Outcome.Failure(Refusal.unknown)
        val current = visit.session()
        val ended = desk.signOuts.end(
            tenant = desk.tenant.id,
            session = current,
            ended = named,
            origin = visit.origin,
        )
        return ended.mapFailure { Refusal.unavailable }.flatMap { isEnded ->
            if (isEnded && named == current.id) visit.signedOut()
            Outcome.Success(Unit).takeIf { isEnded } ?: Outcome.Failure(Refusal.unknown)
        }
    }
}
