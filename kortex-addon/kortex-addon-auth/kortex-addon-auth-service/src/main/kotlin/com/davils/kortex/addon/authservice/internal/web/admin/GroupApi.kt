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
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.api.admin.model.AdminGroup
import com.davils.kortex.addon.authservice.api.admin.model.AdminGroupChange
import com.davils.kortex.addon.authservice.api.admin.model.AdminGroupPage
import com.davils.kortex.addon.authservice.api.admin.model.AdminMemberPage
import com.davils.kortex.addon.authservice.api.admin.operation.AdminAddGroupResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminAddMemberResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListGroupsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListMembersResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminRemoveGroupResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminRemoveMemberResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminRenameGroupResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminGroupService
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter
import com.davils.kortex.addon.authservice.internal.permission.Group
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import kotlin.uuid.Uuid

internal class GroupApi : AdminGroupService {
    private val listGroupsAnswers: AdminAnswers<AdminListGroupsResponse> = AdminAnswers(
        invalid = AdminListGroupsResponse::BadRequest,
        forbidden = AdminListGroupsResponse::Forbidden,
        missing = AdminListGroupsResponse::NotFound,
        unavailable = AdminListGroupsResponse::ServiceUnavailable,
    )

    private val addGroupAnswers: AdminAnswers<AdminAddGroupResponse> = AdminAnswers(
        invalid = AdminAddGroupResponse::BadRequest,
        forbidden = AdminAddGroupResponse::Forbidden,
        missing = AdminAddGroupResponse::NotFound,
        unavailable = AdminAddGroupResponse::ServiceUnavailable,
        conflict = AdminAddGroupResponse::Conflict,
    )

    private val renameGroupAnswers: AdminAnswers<AdminRenameGroupResponse> = AdminAnswers(
        invalid = AdminRenameGroupResponse::BadRequest,
        forbidden = AdminRenameGroupResponse::Forbidden,
        missing = AdminRenameGroupResponse::NotFound,
        unavailable = AdminRenameGroupResponse::ServiceUnavailable,
        conflict = AdminRenameGroupResponse::Conflict,
    )

    private val removeGroupAnswers: AdminAnswers<AdminRemoveGroupResponse> = AdminAnswers(
        invalid = AdminRemoveGroupResponse::BadRequest,
        forbidden = AdminRemoveGroupResponse::Forbidden,
        missing = AdminRemoveGroupResponse::NotFound,
        unavailable = AdminRemoveGroupResponse::ServiceUnavailable,
        conflict = AdminRemoveGroupResponse::Conflict,
    )

    private val listMembersAnswers: AdminAnswers<AdminListMembersResponse> = AdminAnswers(
        invalid = AdminListMembersResponse::BadRequest,
        forbidden = AdminListMembersResponse::Forbidden,
        missing = AdminListMembersResponse::NotFound,
        unavailable = AdminListMembersResponse::ServiceUnavailable,
    )

    private val addMemberAnswers: AdminAnswers<AdminAddMemberResponse> = AdminAnswers(
        invalid = AdminAddMemberResponse::BadRequest,
        forbidden = AdminAddMemberResponse::Forbidden,
        missing = AdminAddMemberResponse::NotFound,
        unavailable = AdminAddMemberResponse::ServiceUnavailable,
        conflict = AdminAddMemberResponse::Conflict,
    )

    private val removeMemberAnswers: AdminAnswers<AdminRemoveMemberResponse> = AdminAnswers(
        invalid = AdminRemoveMemberResponse::BadRequest,
        forbidden = AdminRemoveMemberResponse::Forbidden,
        missing = AdminRemoveMemberResponse::NotFound,
        unavailable = AdminRemoveMemberResponse::ServiceUnavailable,
        conflict = AdminRemoveMemberResponse::Conflict,
    )

    override suspend fun listGroups(tenant: String, after: String?, limit: Int?): AdminListGroupsResponse =
        listGroupsAnswers.answer { call ->
            val most = limit ?: AuditFilter.DEFAULT_LIMIT
            val listed = asked(name = AFTER, id = after) { begin ->
                call.admin.reading.groups(operator = call.operator, after = begin, limit = most)
            }
            listed.map { groups ->
                val next = groups.nextOf(most, Group::id)
                AdminListGroupsResponse.Ok(AdminGroupPage(groups = groups.map(::toldOf), next = next))
            }
        }

    override suspend fun addGroup(tenant: String, body: AdminGroupChange): AdminAddGroupResponse =
        addGroupAnswers.answer { call ->
            val added = call.admin.groups.add(call.operator, body.name)
            added.map { group -> AdminAddGroupResponse.Created(toldOf(group)) }
        }

    override suspend fun renameGroup(tenant: String, group: String, body: AdminGroupChange): AdminRenameGroupResponse =
        renameGroupAnswers.answer { call ->
            val renamed = named(group) { id ->
                call.admin.groups.rename(operator = call.operator, id = id, name = body.name)
            }
            renamed.map { found -> AdminRenameGroupResponse.Ok(toldOf(found)) }
        }

    override suspend fun removeGroup(tenant: String, group: String): AdminRemoveGroupResponse =
        removeGroupAnswers.answer { call ->
            val removed = named(group) { id -> call.admin.groups.remove(call.operator, id) }
            removed.map { AdminRemoveGroupResponse.NoContent }
        }

    override suspend fun listMembers(
        tenant: String,
        group: String,
        after: String?,
        limit: Int?,
    ): AdminListMembersResponse = listMembersAnswers.answer { call ->
        val most = limit ?: AuditFilter.DEFAULT_LIMIT
        val listed = asked(name = AFTER, id = after) { begin ->
            named(group) { id ->
                call.admin.reading.members(operator = call.operator, group = id, after = begin, limit = most)
            }
        }
        listed.map { members ->
            val next = members.nextOf(most) { member -> member }
            AdminListMembersResponse.Ok(AdminMemberPage(members = members.map(Uuid::toString), next = next))
        }
    }

    override suspend fun addMember(tenant: String, group: String, user: String): AdminAddMemberResponse =
        addMemberAnswers.answer { call ->
            val joined = member(group, user) { id, account ->
                call.admin.groups.join(operator = call.operator, id = id, account = account)
            }
            joined.map { AdminAddMemberResponse.NoContent }
        }

    override suspend fun removeMember(tenant: String, group: String, user: String): AdminRemoveMemberResponse =
        removeMemberAnswers.answer { call ->
            val left = member(group, user) { id, account ->
                call.admin.groups.leave(operator = call.operator, id = id, account = account)
            }
            left.map { AdminRemoveMemberResponse.NoContent }
        }

    private suspend fun member(
        group: String,
        user: String,
        change: suspend (Uuid, Uuid) -> Outcome<Unit, PermissionRefusal>,
    ): Outcome<Unit, PermissionRefusal> = named(group) { id -> named(user) { account -> change(id, account) } }

    private fun toldOf(group: Group): AdminGroup = AdminGroup(id = "${group.id}", name = group.name)
}
