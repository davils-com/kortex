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

import com.davils.kortex.addon.authguard.api.model.AgentsPermissionList
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsSubjectKind
import com.davils.kortex.addon.authguard.api.model.AgentsTokenRequest
import com.davils.kortex.addon.authguard.api.operation.AgentsDeclarePermissionsResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsDescribeTenantResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsIssueAgentTokenResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsListChangesResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadPolicyResponse
import com.davils.kortex.addon.authguard.api.operation.AgentsReadRightsResponse
import com.davils.kortex.testing.TestIssuer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val USER: String = "ada"
private const val CUSTOMER: String = "customer"

private suspend fun serviceOf(state: IssuerState): IssuerService = IssuerService(state, IssuedTokens.create(state))

private suspend fun IssuerService.rights(kind: AgentsSubjectKind): List<AgentsRoleGrant> {
    val answer = readRights(tenant = TestIssuer.TENANT, kind = kind, subject = USER)
    return answer.shouldBeInstanceOf<AgentsReadRightsResponse.Ok>().body.grants
}

class IssuerServiceTest : FunSpec({
    context("the mesh interface of a test issuer") {
        test("answers nothing while it is unavailable") {
            val state = IssuerState()
            state.isUnavailable = true
            val service = serviceOf(state)
            val tenant = TestIssuer.TENANT
            service.listChanges(null, null).shouldBeInstanceOf<AgentsListChangesResponse.ServiceUnavailable>()
            service.describeTenant(tenant).shouldBeInstanceOf<AgentsDescribeTenantResponse.ServiceUnavailable>()
            service.readPolicy(tenant).shouldBeInstanceOf<AgentsReadPolicyResponse.ServiceUnavailable>()
            val rights = service.readRights(tenant = tenant, kind = AgentsSubjectKind.USER, subject = USER)
            rights.shouldBeInstanceOf<AgentsReadRightsResponse.ServiceUnavailable>()
        }

        test("knows one tenant, takes every permission and issues no token to an agent") {
            val service = serviceOf(IssuerState())
            val request = AgentsTokenRequest(audience = "ledger")
            service.describeTenant("other").shouldBeInstanceOf<AgentsDescribeTenantResponse.NotFound>()
            service.issueAgentToken("test", request).shouldBeInstanceOf<AgentsIssueAgentTokenResponse.Forbidden>()
            service.declarePermissions(AgentsPermissionList(emptyList())) shouldBe
                AgentsDeclarePermissionsResponse.NoContent
        }

        test("tells the roles of users only, each role once") {
            val state = IssuerState()
            val service = serviceOf(state)
            state.take(user = USER, role = CUSTOMER)
            state.give(USER, AgentsRoleGrant(role = CUSTOMER))
            state.give(USER, AgentsRoleGrant(role = "clerk"))
            state.give(USER, AgentsRoleGrant(role = CUSTOMER, type = "account", resource = "a-1"))
            service.rights(AgentsSubjectKind.CLIENT).shouldBeEmpty()
            val grants = service.rights(AgentsSubjectKind.USER)
            grants shouldHaveSize 2
            grants.last().resource shouldBe "a-1"
        }

        test("tells only what changed after the last look") {
            val state = IssuerState()
            val service = serviceOf(state)
            state.signOut(USER)
            state.signOut(USER)
            val whole = service.listChanges(null, null).shouldBeInstanceOf<AgentsListChangesResponse.Ok>().body
            whole.isWhole shouldBe true
            whole.changes.map { change -> change.subject } shouldBe listOf("$USER-0", "$USER-1")
            val next = service.listChanges("1", null).shouldBeInstanceOf<AgentsListChangesResponse.Ok>().body
            next.isWhole shouldBe false
            next.changes shouldHaveSize 1
        }

        test("shows no user") {
            val state = IssuerState()
            val tokens = IssuedTokens.create(state)
            val issuer = TestIssuer(port = 1, state = state, tokens = tokens)
            listOf(issuer, tokens, IssuerService(state, tokens)).map { shown -> "$shown" } shouldBe
                listOf("TestIssuer(1)", "IssuedTokens", "IssuerService")
        }
    }
})
