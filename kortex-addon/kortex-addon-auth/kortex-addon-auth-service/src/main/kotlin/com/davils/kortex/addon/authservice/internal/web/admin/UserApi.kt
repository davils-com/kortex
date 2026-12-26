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

import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.api.admin.model.AdminInvitation
import com.davils.kortex.addon.authservice.api.admin.model.AdminStateChange
import com.davils.kortex.addon.authservice.api.admin.model.AdminUserPage
import com.davils.kortex.addon.authservice.api.admin.model.AdminUserState
import com.davils.kortex.addon.authservice.api.admin.model.AdminWantedState
import com.davils.kortex.addon.authservice.api.admin.operation.AdminChangeUserStateResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminDescribeUserResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminEndUserSessionsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminInviteUserResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListUsersResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminRemoveUserFactorsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminRemoveUserResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminUserService
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.administration.ListedAccount
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal

internal class UserApi : AdminUserService {
    private val listUsersAnswers: AdminAnswers<AdminListUsersResponse> = AdminAnswers(
        invalid = AdminListUsersResponse::BadRequest,
        forbidden = AdminListUsersResponse::Forbidden,
        missing = AdminListUsersResponse::NotFound,
        unavailable = AdminListUsersResponse::ServiceUnavailable,
    )

    private val inviteUserAnswers: AdminAnswers<AdminInviteUserResponse> = AdminAnswers(
        invalid = AdminInviteUserResponse::BadRequest,
        forbidden = AdminInviteUserResponse::Forbidden,
        missing = AdminInviteUserResponse::NotFound,
        unavailable = AdminInviteUserResponse::ServiceUnavailable,
        conflict = AdminInviteUserResponse::Conflict,
    )

    private val describeUserAnswers: AdminAnswers<AdminDescribeUserResponse> = AdminAnswers(
        invalid = AdminDescribeUserResponse::BadRequest,
        forbidden = AdminDescribeUserResponse::Forbidden,
        missing = AdminDescribeUserResponse::NotFound,
        unavailable = AdminDescribeUserResponse::ServiceUnavailable,
    )

    private val removeUserAnswers: AdminAnswers<AdminRemoveUserResponse> = AdminAnswers(
        invalid = AdminRemoveUserResponse::BadRequest,
        forbidden = AdminRemoveUserResponse::Forbidden,
        missing = AdminRemoveUserResponse::NotFound,
        unavailable = AdminRemoveUserResponse::ServiceUnavailable,
        conflict = AdminRemoveUserResponse::Conflict,
    )

    private val changeUserStateAnswers: AdminAnswers<AdminChangeUserStateResponse> = AdminAnswers(
        invalid = AdminChangeUserStateResponse::BadRequest,
        forbidden = AdminChangeUserStateResponse::Forbidden,
        missing = AdminChangeUserStateResponse::NotFound,
        unavailable = AdminChangeUserStateResponse::ServiceUnavailable,
        conflict = AdminChangeUserStateResponse::Conflict,
    )

    private val endUserSessionsAnswers: AdminAnswers<AdminEndUserSessionsResponse> = AdminAnswers(
        invalid = AdminEndUserSessionsResponse::BadRequest,
        forbidden = AdminEndUserSessionsResponse::Forbidden,
        missing = AdminEndUserSessionsResponse::NotFound,
        unavailable = AdminEndUserSessionsResponse::ServiceUnavailable,
        conflict = AdminEndUserSessionsResponse::Conflict,
    )

    private val removeUserFactorsAnswers: AdminAnswers<AdminRemoveUserFactorsResponse> = AdminAnswers(
        invalid = AdminRemoveUserFactorsResponse::BadRequest,
        forbidden = AdminRemoveUserFactorsResponse::Forbidden,
        missing = AdminRemoveUserFactorsResponse::NotFound,
        unavailable = AdminRemoveUserFactorsResponse::ServiceUnavailable,
        conflict = AdminRemoveUserFactorsResponse::Conflict,
    )

    override suspend fun listUsers(
        tenant: String,
        state: AdminUserState?,
        name: String?,
        after: String?,
        limit: Int?,
    ): AdminListUsersResponse = listUsersAnswers.answer { call ->
        val most = limit ?: AuditFilter.DEFAULT_LIMIT
        val wanted = state?.let { found -> AccountState.of(found.value) }
        val listed = name?.let { found -> call.admin.reading.named(call.operator, found) }
            ?: asked(name = AFTER, id = after) { begin ->
                call.admin.reading.accounts(operator = call.operator, state = wanted, after = begin, limit = most)
            }
        listed.map { users ->
            val next = users.nextOf(most, ListedAccount::id).takeIf { name == null }
            AdminListUsersResponse.Ok(AdminUserPage(users = users.map(UserForms::user), next = next))
        }
    }

    override suspend fun inviteUser(tenant: String, body: AdminInvitation): AdminInviteUserResponse =
        inviteUserAnswers.answer { call ->
            val invited = call.admin.accounts.invite(call.operator, body.email)
            invited.map { AdminInviteUserResponse.NoContent }
        }

    override suspend fun describeUser(tenant: String, user: String): AdminDescribeUserResponse =
        describeUserAnswers.answer { call ->
            named(user) { id -> call.admin.reading.account(call.operator, id) }.flatMap { found ->
                val profile = call.desk.profiles.load(tenant = call.desk.tenant.id, account = found.account.id)
                val told = profile.mapFailure { PermissionRefusal(PermissionProblem.Unavailable) }
                told.map { known -> AdminDescribeUserResponse.Ok(UserForms.details(found, known.fields)) }
            }
        }

    override suspend fun removeUser(tenant: String, user: String): AdminRemoveUserResponse =
        removeUserAnswers.answer { call ->
            val removed = named(user) { id -> call.admin.accounts.remove(call.operator, id) }
            removed.map { AdminRemoveUserResponse.NoContent }
        }

    override suspend fun changeUserState(
        tenant: String,
        user: String,
        body: AdminStateChange,
    ): AdminChangeUserStateResponse = changeUserStateAnswers.answer { call ->
        val changed = named(user) { id ->
            val accounts = call.admin.accounts
            when (body.state == AdminWantedState.ACTIVE) {
                true -> accounts.allow(call.operator, id)
                false -> accounts.block(call.operator, id)
            }
        }
        changed.map { AdminChangeUserStateResponse.NoContent }
    }

    override suspend fun endUserSessions(tenant: String, user: String): AdminEndUserSessionsResponse =
        endUserSessionsAnswers.answer { call ->
            val ended = named(user) { id -> call.admin.accounts.signOut(call.operator, id) }
            ended.map { AdminEndUserSessionsResponse.NoContent }
        }

    override suspend fun removeUserFactors(tenant: String, user: String): AdminRemoveUserFactorsResponse =
        removeUserFactorsAnswers.answer { call ->
            val removed = named(user) { id -> call.admin.accounts.resetFactors(call.operator, id) }
            removed.map { AdminRemoveUserFactorsResponse.NoContent }
        }
}
