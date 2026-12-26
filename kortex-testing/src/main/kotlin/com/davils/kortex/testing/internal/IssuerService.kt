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

package com.davils.kortex.testing.internal

import com.davils.kortex.addon.authguard.api.model.AgentsChangeList
import com.davils.kortex.addon.authguard.api.model.AgentsError
import com.davils.kortex.addon.authguard.api.model.AgentsErrorCode
import com.davils.kortex.addon.authguard.api.model.AgentsPermissionList
import com.davils.kortex.addon.authguard.api.model.AgentsRights
import com.davils.kortex.addon.authguard.api.model.AgentsSubjectKind
import com.davils.kortex.addon.authguard.api.model.AgentsTenant
import com.davils.kortex.addon.authguard.api.model.AgentsTokenRequest
import com.davils.kortex.addon.authguard.api.operation.AgentsDeclarePermissionsResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsDescribeTenantResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsIssueAgentTokenResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsListChangesResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadPolicyResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadRightsResponse
import com.davils.kortex.addon.authguard.api.server.AgentsChangeService
import com.davils.kortex.addon.authguard.api.server.AgentsPermissionService
import com.davils.kortex.addon.authguard.api.server.AgentsTenantService
import com.davils.kortex.addon.authguard.api.server.AgentsTokenService
import com.davils.kortex.testing.TestIssuer

private const val MOST: Int = 1_000
private val unavailable: AgentsError = AgentsError(AgentsErrorCode.UNAVAILABLE)

internal class IssuerService(private val state: IssuerState, private val tokens: IssuedTokens) :
    AgentsChangeService,
    AgentsTenantService,
    AgentsTokenService,
    AgentsPermissionService {
    override suspend fun listChanges(after: String?, page: String?): AgentsListChangesResponse {
        if (state.isUnavailable) return AgentsListChangesResponse.ServiceUnavailable(unavailable)
        val changes = state.changes
        val begin = (after ?: "0").toInt()
        val listed = AgentsChangeList(
            position = "${changes.size}",
            isWhole = after == null,
            address = IssuedTokens.ADDRESS,
            changes = changes.drop(begin).takeLast(MOST),
        )
        return AgentsListChangesResponse.Ok(listed)
    }

    override suspend fun describeTenant(tenant: String): AgentsDescribeTenantResponse {
        if (state.isUnavailable) return AgentsDescribeTenantResponse.ServiceUnavailable(unavailable)
        val known = AgentsTenant(name = TestIssuer.TENANT, issuer = IssuedTokens.ISSUER, keys = tokens.keys())
        return AgentsDescribeTenantResponse.Ok(known).takeIf { tenant == TestIssuer.TENANT }
            ?: AgentsDescribeTenantResponse.NotFound(AgentsError(AgentsErrorCode.UNKNOWN))
    }

    override suspend fun issueAgentToken(tenant: String, body: AgentsTokenRequest): AgentsIssueAgentTokenResponse =
        AgentsIssueAgentTokenResponse.Forbidden(AgentsError(AgentsErrorCode.REFUSED))

    override suspend fun readPolicy(tenant: String): AgentsReadPolicyResponse =
        AgentsReadPolicyResponse.ServiceUnavailable(unavailable).takeIf { state.isUnavailable }
            ?: AgentsReadPolicyResponse.Ok(state.policy)

    override suspend fun readRights(
        tenant: String,
        kind: AgentsSubjectKind,
        subject: String,
    ): AgentsReadRightsResponse {
        if (state.isUnavailable) return AgentsReadRightsResponse.ServiceUnavailable(unavailable)
        val grants = subject.takeIf { kind == AgentsSubjectKind.USER }?.let(state::grantsOf)
        return AgentsReadRightsResponse.Ok(AgentsRights(groups = emptyList(), grants = grants.orEmpty()))
    }

    override suspend fun declarePermissions(body: AgentsPermissionList): AgentsDeclarePermissionsResponse =
        AgentsDeclarePermissionsResponse.NoContent

    override fun toString(): String = "IssuerService"
}
