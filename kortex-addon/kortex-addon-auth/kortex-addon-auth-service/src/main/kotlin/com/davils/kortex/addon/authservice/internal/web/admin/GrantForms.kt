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

import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.api.admin.model.AdminAssignment
import com.davils.kortex.addon.authservice.api.admin.model.AdminAssignmentKind
import com.davils.kortex.addon.authservice.api.admin.model.AdminAssignmentRequest
import com.davils.kortex.addon.authservice.api.admin.model.AdminAssignmentState
import com.davils.kortex.addon.authservice.api.admin.model.AdminGrant
import com.davils.kortex.addon.authservice.api.admin.model.AdminSubject
import com.davils.kortex.addon.authservice.api.admin.model.AdminSubjectKind
import com.davils.kortex.addon.authservice.internal.permission.Assignment
import com.davils.kortex.addon.authservice.internal.permission.AssignmentKind
import com.davils.kortex.addon.authservice.internal.permission.NewAssignment
import com.davils.kortex.addon.authservice.internal.permission.Subject
import com.davils.kortex.addon.authservice.internal.permission.SubjectKind

internal object GrantForms {
    fun read(request: AdminAssignmentRequest): NewAssignment = NewAssignment(
        subject = Subject(SubjectKind.of(request.subject.kind.value), request.subject.id),
        kind = AssignmentKind.of(request.kind?.value ?: AssignmentKind.Standing.stored),
        grant = AgentsRoleGrant(
            role = request.grant.role,
            unit = request.grant.unit,
            type = request.grant.type,
            resource = request.grant.resource,
            begin = request.grant.begin,
            end = request.grant.end,
        ),
        reason = request.reason,
    )

    fun write(assignment: Assignment): AdminAssignment = AdminAssignment(
        id = "${assignment.id}",
        subject = AdminSubject(kind = AdminSubjectKind(assignment.subject.kind.stored), id = assignment.subject.id),
        kind = AdminAssignmentKind(assignment.kind.stored),
        state = AdminAssignmentState(assignment.state.stored),
        grant = AdminGrant(
            role = assignment.grant.role,
            unit = assignment.grant.unit,
            type = assignment.grant.type,
            resource = assignment.grant.resource,
            begin = assignment.grant.begin,
            end = assignment.grant.end,
        ),
        reason = assignment.reason,
        author = assignment.author,
        decider = assignment.decider,
        at = assignment.at,
    )
}
