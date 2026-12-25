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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicyEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicyList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBindingEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBindingList
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleList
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
import kotlinx.coroutines.flow.map

internal class AccessApi(private val parts: suspend () -> Parts) : ControlPlaneAccessService {
    override suspend fun listRoles(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListRolesResponse = listed(
        outcome = parts().roleDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListRolesResponse.Ok(
                ControlPlaneRoleList(items = found.items, resourceVersion = found.revision, `continue` = found.next),
            )
        },
        forbidden = ControlPlaneListRolesResponse::Forbidden,
        gone = ControlPlaneListRolesResponse::Gone,
        unavailable = ControlPlaneListRolesResponse::ServiceUnavailable,
    )

    override suspend fun watchRoles(resourceVersion: Long?): ControlPlaneWatchRolesResponse = watched(
        outcome = parts().roleDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchRolesResponse.Ok(
                changes.map { change -> eventOf(Kinds.roles, change, ::ControlPlaneRoleEvent) },
            )
        },
        forbidden = ControlPlaneWatchRolesResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchRolesResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchRolesResponse::ServiceUnavailable,
    )

    override suspend fun getRole(name: String, minResourceVersion: Long?): ControlPlaneGetRoleResponse = got(
        outcome = parts().roleDesk.get(name, minResourceVersion),
        ok = ControlPlaneGetRoleResponse::Ok,
        forbidden = ControlPlaneGetRoleResponse::Forbidden,
        notFound = ControlPlaneGetRoleResponse::NotFound,
        unavailable = ControlPlaneGetRoleResponse::ServiceUnavailable,
    )

    override suspend fun putRole(name: String, body: ControlPlaneRole): ControlPlanePutRoleResponse = written(
        outcome = parts().roleDesk.put(name, body),
        ok = ControlPlanePutRoleResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutRoleResponse::BadRequest,
            forbidden = ControlPlanePutRoleResponse::Forbidden,
            conflict = ControlPlanePutRoleResponse::Conflict,
            unavailable = ControlPlanePutRoleResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteRole(name: String, resourceVersion: Long?): ControlPlaneDeleteRoleResponse = deleted(
        outcome = parts().roleDesk.delete(name, resourceVersion),
        done = ControlPlaneDeleteRoleResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDeleteRoleResponse::Forbidden,
            notFound = ControlPlaneDeleteRoleResponse::NotFound,
            conflict = ControlPlaneDeleteRoleResponse::Conflict,
            unavailable = ControlPlaneDeleteRoleResponse::ServiceUnavailable,
        ),
    )

    override suspend fun listRoleBindings(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListRoleBindingsResponse = listed(
        outcome = parts().bindingDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListRoleBindingsResponse.Ok(
                ControlPlaneRoleBindingList(
                    items = found.items,
                    resourceVersion = found.revision,
                    `continue` = found.next,
                ),
            )
        },
        forbidden = ControlPlaneListRoleBindingsResponse::Forbidden,
        gone = ControlPlaneListRoleBindingsResponse::Gone,
        unavailable = ControlPlaneListRoleBindingsResponse::ServiceUnavailable,
    )

    override suspend fun watchRoleBindings(resourceVersion: Long?): ControlPlaneWatchRoleBindingsResponse = watched(
        outcome = parts().bindingDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchRoleBindingsResponse.Ok(
                changes.map { change -> eventOf(Kinds.roleBindings, change, ::ControlPlaneRoleBindingEvent) },
            )
        },
        forbidden = ControlPlaneWatchRoleBindingsResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchRoleBindingsResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchRoleBindingsResponse::ServiceUnavailable,
    )

    override suspend fun getRoleBinding(name: String, minResourceVersion: Long?): ControlPlaneGetRoleBindingResponse =
        got(
            outcome = parts().bindingDesk.get(name, minResourceVersion),
            ok = ControlPlaneGetRoleBindingResponse::Ok,
            forbidden = ControlPlaneGetRoleBindingResponse::Forbidden,
            notFound = ControlPlaneGetRoleBindingResponse::NotFound,
            unavailable = ControlPlaneGetRoleBindingResponse::ServiceUnavailable,
        )

    override suspend fun putRoleBinding(
        name: String,
        body: ControlPlaneRoleBinding,
    ): ControlPlanePutRoleBindingResponse = written(
        outcome = parts().bindingDesk.put(name, body),
        ok = ControlPlanePutRoleBindingResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutRoleBindingResponse::BadRequest,
            forbidden = ControlPlanePutRoleBindingResponse::Forbidden,
            conflict = ControlPlanePutRoleBindingResponse::Conflict,
            unavailable = ControlPlanePutRoleBindingResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteRoleBinding(
        name: String,
        resourceVersion: Long?,
    ): ControlPlaneDeleteRoleBindingResponse = deleted(
        outcome = parts().bindingDesk.delete(name, resourceVersion),
        done = ControlPlaneDeleteRoleBindingResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDeleteRoleBindingResponse::Forbidden,
            notFound = ControlPlaneDeleteRoleBindingResponse::NotFound,
            conflict = ControlPlaneDeleteRoleBindingResponse::Conflict,
            unavailable = ControlPlaneDeleteRoleBindingResponse::ServiceUnavailable,
        ),
    )

    override suspend fun listAccessPolicies(
        limit: Int?,
        `continue`: String?,
        minResourceVersion: Long?,
    ): ControlPlaneListAccessPoliciesResponse = listed(
        outcome = parts().policyDesk.list(limit, `continue`, minResourceVersion),
        ok = { found ->
            ControlPlaneListAccessPoliciesResponse.Ok(
                ControlPlaneAccessPolicyList(
                    items = found.items,
                    resourceVersion = found.revision,
                    `continue` = found.next,
                ),
            )
        },
        forbidden = ControlPlaneListAccessPoliciesResponse::Forbidden,
        gone = ControlPlaneListAccessPoliciesResponse::Gone,
        unavailable = ControlPlaneListAccessPoliciesResponse::ServiceUnavailable,
    )

    override suspend fun watchAccessPolicies(resourceVersion: Long?): ControlPlaneWatchAccessPoliciesResponse = watched(
        outcome = parts().policyDesk.watch(resourceVersion),
        ok = { changes ->
            ControlPlaneWatchAccessPoliciesResponse.Ok(
                changes.map { change -> eventOf(Kinds.accessPolicies, change, ::ControlPlaneAccessPolicyEvent) },
            )
        },
        forbidden = ControlPlaneWatchAccessPoliciesResponse::Forbidden,
        tooMany = { error -> ControlPlaneWatchAccessPoliciesResponse.TooManyRequests(error, RETRY_SECONDS) },
        unavailable = ControlPlaneWatchAccessPoliciesResponse::ServiceUnavailable,
    )

    override suspend fun getAccessPolicy(name: String, minResourceVersion: Long?): ControlPlaneGetAccessPolicyResponse =
        got(
            outcome = parts().policyDesk.get(name, minResourceVersion),
            ok = ControlPlaneGetAccessPolicyResponse::Ok,
            forbidden = ControlPlaneGetAccessPolicyResponse::Forbidden,
            notFound = ControlPlaneGetAccessPolicyResponse::NotFound,
            unavailable = ControlPlaneGetAccessPolicyResponse::ServiceUnavailable,
        )

    override suspend fun putAccessPolicy(
        name: String,
        body: ControlPlaneAccessPolicy,
    ): ControlPlanePutAccessPolicyResponse = written(
        outcome = parts().policyDesk.put(name, body),
        ok = ControlPlanePutAccessPolicyResponse::Ok,
        writes = Writes(
            badRequest = ControlPlanePutAccessPolicyResponse::BadRequest,
            forbidden = ControlPlanePutAccessPolicyResponse::Forbidden,
            conflict = ControlPlanePutAccessPolicyResponse::Conflict,
            unavailable = ControlPlanePutAccessPolicyResponse::ServiceUnavailable,
        ),
    )

    override suspend fun deleteAccessPolicy(
        name: String,
        resourceVersion: Long?,
    ): ControlPlaneDeleteAccessPolicyResponse = deleted(
        outcome = parts().policyDesk.delete(name, resourceVersion),
        done = ControlPlaneDeleteAccessPolicyResponse.NoContent,
        deletes = Deletes(
            forbidden = ControlPlaneDeleteAccessPolicyResponse::Forbidden,
            notFound = ControlPlaneDeleteAccessPolicyResponse::NotFound,
            conflict = ControlPlaneDeleteAccessPolicyResponse::Conflict,
            unavailable = ControlPlaneDeleteAccessPolicyResponse::ServiceUnavailable,
        ),
    )
}
