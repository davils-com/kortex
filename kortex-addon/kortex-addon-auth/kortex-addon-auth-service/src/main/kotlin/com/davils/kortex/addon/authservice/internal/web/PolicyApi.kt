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
import com.davils.kortex.addon.authguard.api.model.AgentsError
import com.davils.kortex.addon.authguard.api.model.AgentsErrorCode
import com.davils.kortex.addon.authguard.api.model.AgentsPermissionList
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRights
import com.davils.kortex.addon.authguard.api.model.AgentsSubjectKind
import com.davils.kortex.addon.authguard.api.operation.AgentsDeclarePermissionsResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadPolicyResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadRightsResponse
import com.davils.kortex.addon.authguard.api.server.AgentsPermissionService
import com.davils.kortex.addon.authservice.internal.permission.PolicyDesk
import com.davils.kortex.addon.authservice.internal.permission.Subject
import com.davils.kortex.addon.authservice.internal.permission.SubjectKind
import com.davils.kortex.network.server.currentPeer

internal class PolicyApi(private val opened: suspend () -> PolicyDesk) : AgentsPermissionService {
    override suspend fun declarePermissions(body: AgentsPermissionList): AgentsDeclarePermissionsResponse {
        val peer = currentPeer()?.id ?: return AgentsDeclarePermissionsResponse.Forbidden(refused)
        return when (val declared = opened().declare(peer, body.permissions)) {
            is Outcome.Success -> {
                AgentsDeclarePermissionsResponse.NoContent.takeIf { declared.value }
                    ?: AgentsDeclarePermissionsResponse.Forbidden(refused)
            }

            is Outcome.Failure -> {
                AgentsDeclarePermissionsResponse.ServiceUnavailable(unavailable)
            }
        }
    }

    override suspend fun readPolicy(tenant: String): AgentsReadPolicyResponse =
        when (val read = opened().policyOf(tenant)) {
            is Outcome.Success -> {
                told(read.value)
            }

            is Outcome.Failure -> {
                AgentsReadPolicyResponse.ServiceUnavailable(unavailable)
            }
        }

    override suspend fun readRights(
        tenant: String,
        kind: AgentsSubjectKind,
        subject: String,
    ): AgentsReadRightsResponse {
        val known = SubjectKind.entries.firstOrNull { found -> found.stored == kind.value }
            ?: return AgentsReadRightsResponse.NotFound(unknown)
        return when (val read = opened().rightsOf(tenant, Subject(known, subject))) {
            is Outcome.Success -> {
                told(read.value)
            }

            is Outcome.Failure -> {
                AgentsReadRightsResponse.ServiceUnavailable(unavailable)
            }
        }
    }

    private fun told(policy: AgentsPolicy?): AgentsReadPolicyResponse {
        if (policy == null) return AgentsReadPolicyResponse.NotFound(unknown)
        return AgentsReadPolicyResponse.Ok(policy)
    }

    private fun told(rights: AgentsRights?): AgentsReadRightsResponse {
        if (rights == null) return AgentsReadRightsResponse.NotFound(unknown)
        return AgentsReadRightsResponse.Ok(rights)
    }

    private companion object {
        private val unknown: AgentsError = AgentsError(AgentsErrorCode.UNKNOWN)
        private val refused: AgentsError = AgentsError(AgentsErrorCode.REFUSED)
        private val unavailable: AgentsError = AgentsError(AgentsErrorCode.UNAVAILABLE)
    }
}
