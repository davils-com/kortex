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
import com.davils.kortex.addon.authservice.api.admin.model.AdminAssignmentPage
import com.davils.kortex.addon.authservice.api.admin.model.AdminAssignmentRequest
import com.davils.kortex.addon.authservice.api.admin.model.AdminDecision
import com.davils.kortex.addon.authservice.api.admin.model.AdminEmergencyRequest
import com.davils.kortex.addon.authservice.api.admin.model.AdminSubjectKind
import com.davils.kortex.addon.authservice.api.admin.operation.AdminAddAssignmentResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminBeginEmergencyResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminDecideAssignmentResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminEndAssignmentResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListAssignmentsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListOwnAssignmentsResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminAssignmentService
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter
import com.davils.kortex.addon.authservice.internal.permission.Assignment
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import com.davils.kortex.addon.authservice.internal.permission.Subject
import com.davils.kortex.addon.authservice.internal.permission.SubjectKind
import kotlin.time.Duration.Companion.minutes

internal class AssignmentApi : AdminAssignmentService {
    private val listAssignmentsAnswers: AdminAnswers<AdminListAssignmentsResponse> = AdminAnswers(
        invalid = AdminListAssignmentsResponse::BadRequest,
        forbidden = AdminListAssignmentsResponse::Forbidden,
        missing = AdminListAssignmentsResponse::NotFound,
        unavailable = AdminListAssignmentsResponse::ServiceUnavailable,
    )

    private val addAssignmentAnswers: AdminAnswers<AdminAddAssignmentResponse> = AdminAnswers(
        invalid = AdminAddAssignmentResponse::BadRequest,
        forbidden = AdminAddAssignmentResponse::Forbidden,
        missing = AdminAddAssignmentResponse::NotFound,
        unavailable = AdminAddAssignmentResponse::ServiceUnavailable,
        conflict = AdminAddAssignmentResponse::Conflict,
    )

    private val endAssignmentAnswers: AdminAnswers<AdminEndAssignmentResponse> = AdminAnswers(
        invalid = AdminEndAssignmentResponse::BadRequest,
        forbidden = AdminEndAssignmentResponse::Forbidden,
        missing = AdminEndAssignmentResponse::NotFound,
        unavailable = AdminEndAssignmentResponse::ServiceUnavailable,
        conflict = AdminEndAssignmentResponse::Conflict,
    )

    private val decideAssignmentAnswers: AdminAnswers<AdminDecideAssignmentResponse> = AdminAnswers(
        invalid = AdminDecideAssignmentResponse::BadRequest,
        forbidden = AdminDecideAssignmentResponse::Forbidden,
        missing = AdminDecideAssignmentResponse::NotFound,
        unavailable = AdminDecideAssignmentResponse::ServiceUnavailable,
        conflict = AdminDecideAssignmentResponse::Conflict,
    )

    private val listOwnAssignmentsAnswers: AdminAnswers<AdminListOwnAssignmentsResponse> = AdminAnswers(
        invalid = AdminListOwnAssignmentsResponse::BadRequest,
        forbidden = AdminListOwnAssignmentsResponse::Forbidden,
        missing = AdminListOwnAssignmentsResponse::NotFound,
        unavailable = AdminListOwnAssignmentsResponse::ServiceUnavailable,
    )

    private val beginEmergencyAnswers: AdminAnswers<AdminBeginEmergencyResponse> = AdminAnswers(
        invalid = AdminBeginEmergencyResponse::BadRequest,
        forbidden = AdminBeginEmergencyResponse::Forbidden,
        missing = AdminBeginEmergencyResponse::NotFound,
        unavailable = AdminBeginEmergencyResponse::ServiceUnavailable,
    )

    override suspend fun listAssignments(
        tenant: String,
        subjectKind: AdminSubjectKind?,
        subject: String?,
        role: String?,
        after: String?,
        limit: Int?,
    ): AdminListAssignmentsResponse = listAssignmentsAnswers.answer { call ->
        val most = limit ?: AuditFilter.DEFAULT_LIMIT
        val kind = subjectKind?.let { found -> SubjectKind.of(found.value) }
        val wanted = kind?.let { known -> Subject(known, subject.orEmpty()) }
        val isHalf = listOfNotNull(kind, subject).size == 1
        val listed = half.takeIf { isHalf } ?: asked(name = AFTER, id = after) { begin ->
            call.admin.reading.assignments(
                operator = call.operator,
                subject = wanted,
                role = role,
                after = begin,
                limit = most,
            )
        }
        listed.map { found ->
            val next = found.nextOf(most, Assignment::id)
            val page = AdminAssignmentPage(assignments = found.map(GrantForms::write), next = next)
            AdminListAssignmentsResponse.Ok(page)
        }
    }

    override suspend fun addAssignment(tenant: String, body: AdminAssignmentRequest): AdminAddAssignmentResponse =
        addAssignmentAnswers.answer { call ->
            val added = call.admin.assignments.add(call.operator, GrantForms.read(body))
            added.map { found -> AdminAddAssignmentResponse.Created(GrantForms.write(found)) }
        }

    override suspend fun endAssignment(tenant: String, assignment: String): AdminEndAssignmentResponse =
        endAssignmentAnswers.answer { call ->
            val ended = named(assignment) { id -> call.admin.assignments.end(call.operator, id) }
            ended.map { found -> AdminEndAssignmentResponse.Ok(GrantForms.write(found)) }
        }

    override suspend fun decideAssignment(
        tenant: String,
        assignment: String,
        body: AdminDecision,
    ): AdminDecideAssignmentResponse = decideAssignmentAnswers.answer { call ->
        val decided = named(assignment) { id ->
            call.admin.assignments.decide(operator = call.operator, id = id, isApproved = body.isApproved)
        }
        decided.map { found -> AdminDecideAssignmentResponse.Ok(GrantForms.write(found)) }
    }

    override suspend fun listOwnAssignments(tenant: String): AdminListOwnAssignmentsResponse =
        listOwnAssignmentsAnswers.answer { call ->
            call.admin.reading.own(call.operator).map { found ->
                AdminListOwnAssignmentsResponse.Ok(AdminAssignmentPage(found.map(GrantForms::write)))
            }
        }

    override suspend fun beginEmergency(tenant: String, body: AdminEmergencyRequest): AdminBeginEmergencyResponse =
        beginEmergencyAnswers.answer { call ->
            val begun = named(body.assignment) { id ->
                call.admin.assignments.activate(
                    operator = call.operator,
                    id = id,
                    reason = body.reason,
                    lifetime = body.minutes.minutes,
                )
            }
            begun.map { found -> AdminBeginEmergencyResponse.Created(GrantForms.write(found)) }
        }

    private companion object {
        private val half: Outcome<List<Assignment>, PermissionRefusal> =
            Outcome.Failure(PermissionRefusal(PermissionProblem.Invalid, listOf("subject")))
    }
}
