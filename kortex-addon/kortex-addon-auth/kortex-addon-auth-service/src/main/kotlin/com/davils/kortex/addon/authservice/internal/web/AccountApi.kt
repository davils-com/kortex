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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.api.model.AuthPersonalData
import com.davils.kortex.addon.authservice.api.operation.AuthDescribeUserResponse
import com.davils.kortex.addon.authservice.api.operation.AuthExportDataResponse
import com.davils.kortex.addon.authservice.api.operation.AuthRemoveAccountResponse
import com.davils.kortex.addon.authservice.api.server.AuthAccountService
import com.davils.kortex.addon.authservice.internal.permission.Group
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.session.Session

internal class AccountApi : AuthAccountService {
    private val describeUserRefusals: Refusals<AuthDescribeUserResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthDescribeUserResponse::Unauthorized,
            RefusalKind.Missing to AuthDescribeUserResponse::NotFound,
        ),
        unavailable = AuthDescribeUserResponse::ServiceUnavailable,
    )

    private val exportDataRefusals: Refusals<AuthExportDataResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthExportDataResponse::Unauthorized,
            RefusalKind.Forbidden to AuthExportDataResponse::Forbidden,
            RefusalKind.Missing to AuthExportDataResponse::NotFound,
        ),
        unavailable = AuthExportDataResponse::ServiceUnavailable,
    )

    private val removeAccountRefusals: Refusals<AuthRemoveAccountResponse> = Refusals(
        answers = mapOf(
            RefusalKind.Refused to AuthRemoveAccountResponse::Unauthorized,
            RefusalKind.Forbidden to AuthRemoveAccountResponse::Forbidden,
            RefusalKind.Missing to AuthRemoveAccountResponse::NotFound,
            RefusalKind.Conflict to AuthRemoveAccountResponse::Conflict,
        ),
        unavailable = AuthRemoveAccountResponse::ServiceUnavailable,
    )

    override suspend fun describeUser(tenant: String): AuthDescribeUserResponse =
        describeUserRefusals.answer { visit, desk ->
            val session = visit.session()
            val profile = desk.profiles.load(tenant = desk.tenant.id, account = session.account)
            val answered = profile.map { found -> AuthDescribeUserResponse.Ok(PersonalAnswers.user(session, found)) }
            answered.mapFailure { Refusal.unavailable }
        }

    override suspend fun exportData(tenant: String): AuthExportDataResponse = exportDataRefusals.answer { visit, desk ->
        val data = proven(visit, desk).flatMap { session -> dataOf(visit = visit, desk = desk, session = session) }
        data.map { found -> AuthExportDataResponse.Ok(found) }
    }

    override suspend fun removeAccount(tenant: String): AuthRemoveAccountResponse =
        removeAccountRefusals.answer { visit, desk ->
            val allowed = proven(visit, desk).flatMap { session ->
                Outcome.Success(session).takeIf { desk.rules.isLeavingAllowed } ?: Outcome.Failure(Refusal.notAllowed)
            }
            allowed.flatMap { session -> left(visit = visit, desk = desk, session = session) }
        }

    private suspend fun proven(visit: Visit, desk: Desk): Outcome<Session, Refusal> {
        val session = visit.session()
        val isFresh = visit.at - session.authenticatedAt <= desk.rules.login.freshness
        return Outcome.Success(session).takeIf { isFresh } ?: Outcome.Failure(Refusal.proofNeeded)
    }

    private suspend fun left(visit: Visit, desk: Desk, session: Session): Outcome<AuthRemoveAccountResponse, Refusal> {
        val left = desk.admin.accounts.leave(Operator.of(session, visit.origin.network))
        val told = left.mapFailure { refusal ->
            Refusal.lastOwner.takeIf { refusal.problem == PermissionProblem.LastOwner } ?: Refusal.unavailable
        }
        return told.map {
            visit.signedOut()
            AuthRemoveAccountResponse.NoContent
        }
    }

    private suspend fun dataOf(visit: Visit, desk: Desk, session: Session): Outcome<AuthPersonalData, Refusal> {
        val tenant = desk.tenant.id
        val profile = desk.profiles.load(tenant = tenant, account = session.account).getOrNull()
        val user = profile?.let { known -> PersonalAnswers.user(session, known) }
        val sessions = desk.signOuts.list(tenant = tenant, account = session.account).getOrNull()
        val applications = desk.applications.list(session.account).getOrNull()
        val told = desk.admin.reading.personal(Operator.of(session, visit.origin.network))
        val record = told.getOrNull()
        val isWhole = user != null && sessions != null && applications != null && record != null
        if (!isWhole) return Outcome.Failure(Refusal.unavailable)
        val data = AuthPersonalData(
            user = user,
            sessions = sessions.map { found ->
                SessionAnswers.of(session = found.session, current = session.id, listed = found)
            },
            applications = applications.map(PersonalAnswers::application),
            groups = record.groups.map(Group::name),
            roles = record.assignments.map(PersonalAnswers::role),
            activity = record.activity.map(PersonalAnswers::activity),
        )
        return Outcome.Success(data)
    }
}
