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
import com.davils.kore.core.outcome.map
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.internal.account.Profiles
import com.davils.kortex.addon.authservice.internal.administration.Ownership
import com.davils.kortex.addon.authservice.internal.administration.SettingsChanges
import com.davils.kortex.addon.authservice.internal.administration.Tightening
import com.davils.kortex.addon.authservice.internal.authorization.Applications
import com.davils.kortex.addon.authservice.internal.authorization.Authorizing
import com.davils.kortex.addon.authservice.internal.authorization.Leaving
import com.davils.kortex.addon.authservice.internal.enrollment.Enrollments
import com.davils.kortex.addon.authservice.internal.key.KeyChain
import com.davils.kortex.addon.authservice.internal.key.SigningKeys
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.Logins
import com.davils.kortex.addon.authservice.internal.login.StepUps
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.password.PasswordChanges
import com.davils.kortex.addon.authservice.internal.password.PasswordInspection
import com.davils.kortex.addon.authservice.internal.permission.AdminDesk
import com.davils.kortex.addon.authservice.internal.registration.Registrations
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kortex.addon.authservice.internal.session.SignOuts
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.kortex.addon.authservice.internal.token.SubjectDesk
import com.davils.kortex.addon.authservice.internal.token.TokenDesk
import com.davils.krypt.core.SecretText
import com.davils.krypt.jose.jwk.JsonWebKeys

internal class Desk(
    val tenant: Tenant,
    val rules: Rulings,
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val keys: SigningKeys,
    alarm: (String) -> Unit,
    code: SecretText?,
    limits: Tightening,
) {
    private val guard: Guard = Guard(tools, rules.login)
    private val inspection: PasswordInspection = PasswordInspection(rules.password, rules.isKnown)

    val logins: Logins get() = Logins(database = database, tools = tools, rules = rules.login)

    val stepUps: StepUps get() = StepUps(database = database, tools = tools, rules = rules.login)

    val enrollments: Enrollments get() = Enrollments(database = database, tools = tools, rules = rules.login)

    val registrations: Registrations
        get() = Registrations(
            database = database,
            tools = tools,
            rules = rules.registration,
            guard = guard,
            inspection = inspection,
        )

    val passwords: PasswordChanges
        get() = PasswordChanges(database = database, tools = tools, guard = guard, inspection = inspection)

    val signOuts: SignOuts get() = SignOuts(database = database, tools = tools, rules = rules.login)

    val profiles: Profiles get() = Profiles(database, tools.sealing)

    val authorizing: Authorizing
        get() = Authorizing(
            owner = tenant,
            database = database,
            tools = tools,
            rules = rules.tokens,
            guard = guard,
        )

    val applications: Applications
        get() = Applications(owner = tenant.id, database = database, tools = tools, guard = guard)

    val leaving: Leaving
        get() = Leaving(
            owner = tenant,
            database = database,
            tools = tools,
            rules = rules.tokens,
            sessions = rules.login.session,
            guard = guard,
        )

    val admin: AdminDesk = AdminDesk(owner = tenant.id, database = database, tools = tools, alarm = alarm)

    val settings: SettingsChanges = SettingsChanges(admin, limits)

    val ownership: Ownership = Ownership(desk = admin, tools = tools, code = code)

    val subjects: SubjectDesk get() = SubjectDesk(tenant.id, profiles, rules.registration.fields)

    suspend fun chain(): Outcome<KeyChain, OAuthFault> = keys.of(tenant.id).mapFailure { OAuthFault.unavailable }

    suspend fun published(): Outcome<String, OAuthFault> =
        chain().map { chain -> chain.published(JsonWebKeys(tools.crypto)).encode() }

    suspend fun tokens(): Outcome<TokenDesk, OAuthFault> = chain().map { chain ->
        TokenDesk(
            owner = tenant,
            database = database,
            tools = tools,
            rules = rules.tokens,
            sessions = rules.login.session,
            keys = chain,
        )
    }

    suspend fun resume(token: SecretText): Outcome<Session?, Refusal> {
        val digest = tools.tokens.digestOrNull(token) ?: return Outcome.Success(null)
        val owner = tenant.id
        val resumed = database.write(owner) {
            val sessions = Sessions(transaction = this, tenant = owner, rules = rules.login.session)
            sessions.resume(digest, tools.clock.now())
        }
        return resumed.mapFailure { Refusal.unavailable }
    }

    override fun toString(): String = "Desk($tenant)"
}
