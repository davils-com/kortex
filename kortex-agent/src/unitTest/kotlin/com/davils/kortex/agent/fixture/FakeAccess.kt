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

package com.davils.kortex.agent.fixture

import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicyEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicyList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteAccessPolicyResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRoleBindingResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRoleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetAccessPolicyResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRoleBindingResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRoleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListAccessPoliciesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListRoleBindingsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListRolesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutAccessPolicyResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRoleBindingResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRoleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchAccessPoliciesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchRoleBindingsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchRolesResponse
import com.davils.kortex.network.api.controlplane.server.ControlPlaneAccessService
import kotlinx.coroutines.flow.asFlow

private val denied: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.DENIED)

internal class FakeAccess(
    private val policies: List<ControlPlaneAccessPolicy>,
    private val changes: List<ControlPlaneAccessPolicyEvent>,
) : ControlPlaneAccessService {
    @Volatile
    var refusals: Int = 0

    override suspend fun listAccessPolicies(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListAccessPoliciesResponse {
        refusals -= 1
        if (refusals >= 0) return ControlPlaneListAccessPoliciesResponse.Forbidden(denied)
        return ControlPlaneListAccessPoliciesResponse.Ok(
            ControlPlaneAccessPolicyList(items = policies, resourceVersion = LISTED_VERSION),
        )
    }

    override suspend fun watchAccessPolicies(resourceVersion: Long?): ControlPlaneWatchAccessPoliciesResponse =
        ControlPlaneWatchAccessPoliciesResponse.Ok(changes.asFlow())

    override suspend fun deleteAccessPolicy(
        name: String,
        resourceVersion: Long?,
    ): ControlPlaneDeleteAccessPolicyResponse = ControlPlaneDeleteAccessPolicyResponse.Forbidden(denied)

    override suspend fun deleteRole(name: String, resourceVersion: Long?): ControlPlaneDeleteRoleResponse =
        ControlPlaneDeleteRoleResponse.Forbidden(denied)

    override suspend fun deleteRoleBinding(
        name: String,
        resourceVersion: Long?,
    ): ControlPlaneDeleteRoleBindingResponse = ControlPlaneDeleteRoleBindingResponse.Forbidden(denied)

    override suspend fun getAccessPolicy(name: String, minResourceVersion: Long?): ControlPlaneGetAccessPolicyResponse =
        ControlPlaneGetAccessPolicyResponse.Forbidden(denied)

    override suspend fun getRole(name: String, minResourceVersion: Long?): ControlPlaneGetRoleResponse =
        ControlPlaneGetRoleResponse.Forbidden(denied)

    override suspend fun getRoleBinding(name: String, minResourceVersion: Long?): ControlPlaneGetRoleBindingResponse =
        ControlPlaneGetRoleBindingResponse.Forbidden(denied)

    override suspend fun listRoleBindings(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListRoleBindingsResponse = ControlPlaneListRoleBindingsResponse.Forbidden(denied)

    override suspend fun listRoles(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListRolesResponse = ControlPlaneListRolesResponse
        .Forbidden(
            denied,
        )

    override suspend fun putAccessPolicy(
        name: String,
        body: ControlPlaneAccessPolicy,
    ): ControlPlanePutAccessPolicyResponse = ControlPlanePutAccessPolicyResponse.Forbidden(denied)

    override suspend fun putRole(name: String, body: ControlPlaneRole): ControlPlanePutRoleResponse =
        ControlPlanePutRoleResponse.Forbidden(denied)

    override suspend fun putRoleBinding(
        name: String,
        body: ControlPlaneRoleBinding,
    ): ControlPlanePutRoleBindingResponse = ControlPlanePutRoleBindingResponse.Forbidden(denied)

    override suspend fun watchRoleBindings(resourceVersion: Long?): ControlPlaneWatchRoleBindingsResponse =
        ControlPlaneWatchRoleBindingsResponse.Forbidden(denied)

    override suspend fun watchRoles(resourceVersion: Long?): ControlPlaneWatchRolesResponse =
        ControlPlaneWatchRolesResponse.Forbidden(denied)

    companion object {
        const val LISTED_VERSION: Long = 3L
    }
}
