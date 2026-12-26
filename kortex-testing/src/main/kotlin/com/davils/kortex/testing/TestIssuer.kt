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

package com.davils.kortex.testing

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsRole
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.testing.internal.IssuedTokens
import com.davils.kortex.testing.internal.IssuerState
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * An auth service of a test: it signs tokens of users nobody had to register, and tells the agents under test what
 * those users may do. [withTestIssuer] starts one.
 *
 * It keeps everything in memory, asks for no password and signs whatever a test wants, so it belongs into tests only.
 * An agent under test reads a change with its next look at the changes, after its `updateTime`. Thread-safe.
 *
 * @property port the port of 127.0.0.1 on which the issuer serves the mesh interface the agents ask.
 * @since 1.0.0
 */
public class TestIssuer internal constructor(
    public val port: Int,
    private val state: IssuerState,
    private val tokens: IssuedTokens,
) {
    /**
     * Whether the issuer answers every question of an agent with 503, as during an outage of the auth service.
     *
     * @since 1.0.0
     */
    public var isUnavailable: Boolean by state::isUnavailable

    /**
     * Describes a role of the tenant [TENANT], in place of one with the same name.
     *
     * @param name the name of the role.
     * @param permissions what the role allows, such as `payment.pay`, `payment.*` or `*`.
     * @param conditions what has to hold for each of them, such as a largest amount.
     * @since 1.0.0
     */
    public fun role(name: String, permissions: Set<String>, conditions: List<AgentsCondition> = emptyList()) {
        val rules = permissions.map { permission -> AgentsRule(permission = permission, conditions = conditions) }
        state.describe(AgentsRole(name = name, allow = rules))
    }

    /**
     * Gives a role to a user, or limits one the user has already.
     *
     * @param user the id of the user, the subject of the tokens.
     * @param role the name of a role; [role] describes it, before or after this.
     * @param type the type of the resources the role is limited to, or `null` for all.
     * @param resource the one resource of [type] the role is limited to, or `null` for all.
     * @since 1.0.0
     */
    public fun give(user: String, role: String, type: String? = null, resource: String? = null) {
        state.give(user, AgentsRoleGrant(role = role, type = type, resource = resource))
    }

    /**
     * Takes a role from a user.
     *
     * @param user the id of the user.
     * @param role the name of the role.
     * @since 1.0.0
     */
    public fun take(user: String, role: String) {
        state.take(user, role)
    }

    /**
     * Ends the session of a user, so that the agents refuse the tokens [token] returned before.
     *
     * @param user the id of the user.
     * @since 1.0.0
     */
    public fun signOut(user: String) {
        state.signOut(user)
    }

    /**
     * Signs an access token of a user of the tenant [TENANT], as an app gets it after a login.
     *
     * @param user the id of the user; any text will do.
     * @param audience the agent the token is for, usually the name of the service under test.
     * @param assurance how strongly the user signed in.
     * @param lifetime how long the token is valid; a negative one gives a token that expired.
     * @param scopes what the application may do for the user; `permissions` stands for all the user may do.
     * @return the token, for the header `Authorization`.
     * @since 1.0.0
     */
    public suspend fun token(
        user: String,
        audience: String,
        assurance: Assurance = Assurance.Multiple,
        lifetime: Duration = 5.minutes,
        scopes: Set<String> = setOf("permissions"),
    ): String = tokens.sign(
        user = user,
        audience = audience,
        assurance = assurance,
        lifetime = lifetime,
        scopes = scopes,
    )

    /**
     * Shows no user.
     *
     * @return the issuer as text.
     * @since 1.0.0
     */
    override fun toString(): String = "TestIssuer($port)"

    /**
     * Names what every issuer of a test has.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The name of the service, the default of `service` of the addon AuthGuard.
         *
         * @since 1.0.0
         */
        public const val NAME: String = "auth"

        /**
         * The tenant of the users.
         *
         * @since 1.0.0
         */
        public const val TENANT: String = "test"
    }
}
