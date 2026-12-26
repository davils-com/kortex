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

import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.api.admin.model.AdminPermissionList
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicyChange
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicyRestoration
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicyVersionList
import com.davils.kortex.addon.authservice.api.admin.operation.AdminDescribePolicyResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListPermissionsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminListPolicyVersionsResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminPublishPolicyResponse
import com.davils.kortex.addon.authservice.api.admin.operation.AdminRestorePolicyResponse
import com.davils.kortex.addon.authservice.api.admin.server.AdminPolicyService
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter

internal class RoleApi : AdminPolicyService {
    private val listPermissionsAnswers: AdminAnswers<AdminListPermissionsResponse> = AdminAnswers(
        invalid = AdminListPermissionsResponse::BadRequest,
        forbidden = AdminListPermissionsResponse::Forbidden,
        missing = AdminListPermissionsResponse::NotFound,
        unavailable = AdminListPermissionsResponse::ServiceUnavailable,
    )

    private val describePolicyAnswers: AdminAnswers<AdminDescribePolicyResponse> = AdminAnswers(
        invalid = AdminDescribePolicyResponse::BadRequest,
        forbidden = AdminDescribePolicyResponse::Forbidden,
        missing = AdminDescribePolicyResponse::NotFound,
        unavailable = AdminDescribePolicyResponse::ServiceUnavailable,
    )

    private val publishPolicyAnswers: AdminAnswers<AdminPublishPolicyResponse> = AdminAnswers(
        invalid = AdminPublishPolicyResponse::BadRequest,
        forbidden = AdminPublishPolicyResponse::Forbidden,
        missing = AdminPublishPolicyResponse::NotFound,
        unavailable = AdminPublishPolicyResponse::ServiceUnavailable,
        conflict = AdminPublishPolicyResponse::Conflict,
    )

    private val listPolicyVersionsAnswers: AdminAnswers<AdminListPolicyVersionsResponse> = AdminAnswers(
        invalid = AdminListPolicyVersionsResponse::BadRequest,
        forbidden = AdminListPolicyVersionsResponse::Forbidden,
        missing = AdminListPolicyVersionsResponse::NotFound,
        unavailable = AdminListPolicyVersionsResponse::ServiceUnavailable,
    )

    private val restorePolicyAnswers: AdminAnswers<AdminRestorePolicyResponse> = AdminAnswers(
        invalid = AdminRestorePolicyResponse::BadRequest,
        forbidden = AdminRestorePolicyResponse::Forbidden,
        missing = AdminRestorePolicyResponse::NotFound,
        unavailable = AdminRestorePolicyResponse::ServiceUnavailable,
        conflict = AdminRestorePolicyResponse::Conflict,
    )

    override suspend fun listPermissions(tenant: String): AdminListPermissionsResponse =
        listPermissionsAnswers.answer { call ->
            call.admin.reading.permissions(call.operator).map { listed ->
                AdminListPermissionsResponse.Ok(AdminPermissionList(listed.map(PolicyForms::permission)))
            }
        }

    override suspend fun describePolicy(tenant: String, version: Long?): AdminDescribePolicyResponse =
        describePolicyAnswers.answer { call ->
            val found = call.admin.reading.policy(call.operator, version)
            found.map { known -> AdminDescribePolicyResponse.Ok(PolicyForms.write(known)) }
        }

    override suspend fun publishPolicy(tenant: String, body: AdminPolicyChange): AdminPublishPolicyResponse =
        publishPolicyAnswers.answer { call ->
            val published = call.admin.policies.publish(
                operator = call.operator,
                base = body.base,
                document = PolicyForms.read(body),
                reason = body.reason,
            )
            published.map { version -> AdminPublishPolicyResponse.Ok(PolicyForms.write(version)) }
        }

    override suspend fun listPolicyVersions(
        tenant: String,
        before: Long?,
        limit: Int?,
    ): AdminListPolicyVersionsResponse = listPolicyVersionsAnswers.answer { call ->
        val most = limit ?: AuditFilter.DEFAULT_LIMIT
        val listed = call.admin.reading.versions(operator = call.operator, before = before, limit = most)
        listed.map { versions ->
            AdminListPolicyVersionsResponse.Ok(AdminPolicyVersionList(versions.map(PolicyForms::summary)))
        }
    }

    override suspend fun restorePolicy(tenant: String, body: AdminPolicyRestoration): AdminRestorePolicyResponse =
        restorePolicyAnswers.answer { call ->
            val restored = call.admin.policies.restore(
                operator = call.operator,
                base = body.base,
                version = body.version,
                reason = body.reason,
            )
            restored.map { version -> AdminRestorePolicyResponse.Ok(PolicyForms.write(version)) }
        }
}
