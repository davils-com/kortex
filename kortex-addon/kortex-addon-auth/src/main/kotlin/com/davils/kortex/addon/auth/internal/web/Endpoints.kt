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

package com.davils.kortex.addon.auth.internal.web

import com.davils.kapi.runtime.server.operation.Routes
import com.davils.kortex.addon.auth.api.admin.server.AdminAssignmentRoutes
import com.davils.kortex.addon.auth.api.admin.server.AdminAuditRoutes
import com.davils.kortex.addon.auth.api.admin.server.AdminGroupRoutes
import com.davils.kortex.addon.auth.api.admin.server.AdminOwnershipRoutes
import com.davils.kortex.addon.auth.api.admin.server.AdminPolicyRoutes
import com.davils.kortex.addon.auth.api.admin.server.AdminSettingRoutes
import com.davils.kortex.addon.auth.api.admin.server.AdminUnitRoutes
import com.davils.kortex.addon.auth.api.admin.server.AdminUserRoutes
import com.davils.kortex.addon.auth.api.oauth.server.OAuthAuthorizationRoutes
import com.davils.kortex.addon.auth.api.oauth.server.OAuthProviderRoutes
import com.davils.kortex.addon.auth.api.oauth.server.OAuthTokenRoutes
import com.davils.kortex.addon.auth.api.server.AuthAccountRoutes
import com.davils.kortex.addon.auth.api.server.AuthApplicationRoutes
import com.davils.kortex.addon.auth.api.server.AuthFactorRoutes
import com.davils.kortex.addon.auth.api.server.AuthLoginRoutes
import com.davils.kortex.addon.auth.api.server.AuthPasswordRoutes
import com.davils.kortex.addon.auth.api.server.AuthProofRoutes
import com.davils.kortex.addon.auth.api.server.AuthRegistrationRoutes
import com.davils.kortex.addon.auth.api.server.AuthSessionRoutes
import com.davils.kortex.addon.auth.internal.agent.AgentDesk
import com.davils.kortex.addon.auth.internal.web.admin.AssignmentApi
import com.davils.kortex.addon.auth.internal.web.admin.AuditApi
import com.davils.kortex.addon.auth.internal.web.admin.GroupApi
import com.davils.kortex.addon.auth.internal.web.admin.OwnershipApi
import com.davils.kortex.addon.auth.internal.web.admin.RoleApi
import com.davils.kortex.addon.auth.internal.web.admin.SettingApi
import com.davils.kortex.addon.auth.internal.web.admin.UnitApi
import com.davils.kortex.addon.auth.internal.web.admin.UserApi
import com.davils.kortex.addon.authguard.api.server.AgentsChangeRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsPermissionRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsTenantRoutes
import com.davils.kortex.addon.authguard.api.server.AgentsTokenRoutes

internal object Endpoints {
    fun of(desks: suspend () -> Desks, networks: Networks): List<Routes> {
        val generated = listOf(
            AuthLoginRoutes(LoginApi()),
            AuthRegistrationRoutes(RegistrationApi()),
            AuthPasswordRoutes(PasswordApi()),
            AuthAccountRoutes(AccountApi()),
            AuthProofRoutes(ProofApi()),
            AuthFactorRoutes(FactorApi()),
            AuthSessionRoutes(SessionApi()),
            AuthApplicationRoutes(ApplicationApi()),
        )
        return generated.map { routes -> VisitRoutes(generated = routes, desks = desks, networks = networks) }
    }

    fun administration(desks: suspend () -> Desks, networks: Networks): List<Routes> {
        val generated = listOf(
            AdminUserRoutes(UserApi()),
            AdminPolicyRoutes(RoleApi()),
            AdminUnitRoutes(UnitApi()),
            AdminGroupRoutes(GroupApi()),
            AdminAssignmentRoutes(AssignmentApi()),
            AdminAuditRoutes(AuditApi()),
            AdminSettingRoutes(SettingApi()),
            AdminOwnershipRoutes(OwnershipApi()),
        )
        return generated.map { routes -> VisitRoutes(generated = routes, desks = desks, networks = networks) }
    }

    fun agents(opened: suspend () -> AgentDesk): List<Routes> {
        val api = AgentApi(opened)
        return listOf(
            AgentsChangeRoutes(api),
            AgentsTenantRoutes(api),
            AgentsTokenRoutes(api),
            AgentsPermissionRoutes(PolicyApi { opened().policies }),
        )
    }

    fun oauth(desks: suspend () -> Desks, networks: Networks): List<Routes> {
        val generated = listOf(
            OAuthProviderRoutes(ProviderApi()),
            OAuthAuthorizationRoutes(AuthorizationApi()),
            OAuthTokenRoutes(TokenApi()),
        )
        return generated.map { routes -> InquiryRoutes(generated = routes, desks = desks, networks = networks) }
    }
}
