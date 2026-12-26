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

import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authservice.api.admin.model.AdminAttribute
import com.davils.kortex.addon.authservice.api.admin.model.AdminAttributeKind
import com.davils.kortex.addon.authservice.api.admin.model.AdminCondition
import com.davils.kortex.addon.authservice.api.admin.model.AdminPermission
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicy
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicyChange
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicyVersion
import com.davils.kortex.addon.authservice.api.admin.model.AdminRole
import com.davils.kortex.addon.authservice.api.admin.model.AdminRule
import com.davils.kortex.addon.authservice.internal.permission.PolicyDocument
import com.davils.kortex.addon.authservice.internal.permission.PolicyRole
import com.davils.kortex.addon.authservice.internal.permission.PolicyVersion

internal object PolicyForms {
    fun read(change: AdminPolicyChange): PolicyDocument = PolicyDocument(
        roles = change.roles.map(::roleOf),
        exclusions = change.exclusions.orEmpty().map(List<String>::toSet),
        probingUntil = change.probingUntil,
    )

    fun write(version: PolicyVersion): AdminPolicy = AdminPolicy(
        version = version.version,
        roles = version.document.roles.map(::toldOf),
        exclusions = version.document.exclusions.map(Set<String>::toList),
        probingUntil = version.document.probingUntil,
        author = version.author,
        reason = version.reason,
        at = version.at,
    )

    fun summary(version: PolicyVersion): AdminPolicyVersion = AdminPolicyVersion(
        version = version.version,
        author = version.author,
        reason = version.reason,
        at = version.at,
    )

    fun permission(permission: AgentsPermission): AdminPermission = AdminPermission(
        name = permission.name,
        title = permission.title,
        description = permission.description,
        resource = permission.resource,
        isCritical = permission.isCritical,
        attributes = permission.attributes?.map { found ->
            AdminAttribute(name = found.name, kind = AdminAttributeKind(found.kind.value))
        },
    )

    private fun roleOf(role: AdminRole): PolicyRole = PolicyRole(
        name = role.name,
        title = role.title,
        description = role.description,
        includes = role.includes.orEmpty(),
        allow = role.allow.orEmpty().map(::ruleOf),
        deny = role.deny.orEmpty().map(::ruleOf),
        isApprovalRequired = role.isApprovalRequired == true,
        emergencyMinutes = role.emergencyMinutes,
    )

    private fun toldOf(role: PolicyRole): AdminRole = AdminRole(
        name = role.name,
        title = role.title,
        description = role.description,
        includes = role.includes,
        allow = role.allow.map(::toldOf),
        deny = role.deny.map(::toldOf),
        isApprovalRequired = role.isApprovalRequired,
        emergencyMinutes = role.emergencyMinutes,
    )

    private fun ruleOf(rule: AdminRule): AgentsRule = AgentsRule(
        permission = rule.permission,
        conditions = rule.conditions?.map { found ->
            AgentsCondition(
                kind = found.kind,
                name = found.name,
                values = found.values,
                least = found.least,
                most = found.most,
            )
        },
    )

    private fun toldOf(rule: AgentsRule): AdminRule = AdminRule(
        permission = rule.permission,
        conditions = rule.conditions?.map { found ->
            AdminCondition(
                kind = found.kind,
                name = found.name,
                values = found.values,
                least = found.least,
                most = found.most,
            )
        },
    )
}
