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

package com.davils.kortex.addon.authguard

import com.davils.kapi.runtime.client.ApiClient
import com.davils.kapi.runtime.client.ClientSettingsBuilder
import com.davils.kapi.runtime.core.security.TokenSource
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.addon.authguard.internal.token.AgentTokens
import com.davils.kortex.addon.authguard.internal.token.Callers
import com.davils.kortex.addon.authguard.internal.token.OwnTenant
import com.davils.kortex.addon.authguard.internal.token.TokenAuthorizer
import com.davils.kortex.addon.authguard.permission.Permissions
import com.davils.kortex.network.client.ServiceClients
import kotlinx.coroutines.withContext
import com.davils.kapi.runtime.core.security.credentials as credentialsOf

/**
 * What an agent knows about the caller of its operations, the instance of the addon [AuthGuard].
 *
 * Thread-safe.
 *
 * @property permissions decides what the caller of the current call may do.
 *
 * @since 1.0.0
 */
public class AuthGuardSession internal constructor(
    private val clients: ServiceClients,
    private val tokens: AgentTokens,
    public val permissions: Permissions,
) {
    /**
     * Returns whom the current call acts for.
     *
     * @return the caller, or `null` outside of a call and for an operation that asks for no token.
     * @since 1.0.0
     */
    public suspend fun caller(): AuthCaller? = currentPrincipal()?.let(Callers::callerOf)

    /**
     * Returns a client of another agent whose calls act for the caller of the current one.
     *
     * The token of the caller never leaves this agent: the auth service exchanges it for one that is meant for
     * [service], still names the user and, besides, this agent, and does not outlive the first one. The auth service
     * has to allow this agent to call [service]. Outside of a call, use [asItself].
     *
     * ```kotlin
     * val payments = PaymentClient(guard.api("payment"))
     * ```
     *
     * @param service the name of the agent to call.
     * @param audience what the tokens of that agent are meant for; its name by default.
     * @param configure changes the settings, such as the resilience of the client.
     * @return a client like the one of [ServiceClients.api], with the credential of the scheme `auth`.
     * @throws IllegalArgumentException when [service] is not the name of a service.
     * @throws IllegalStateException when the clients were closed by the shutdown of the service.
     * @throws com.davils.kore.core.validation.ValidationException when the settings are invalid.
     * @since 1.0.0
     */
    public fun api(
        service: String,
        audience: String = service,
        configure: ClientSettingsBuilder.() -> Unit = {},
    ): ApiClient = clients.api(service) {
        credentials = credentialsOf { scheme(TokenAuthorizer.SCHEME, TokenSource { tokens.tokenFor(audience) }) }
        configure()
    }

    /**
     * Runs [block], whose calls through [api] act for this agent itself in [tenant], not for a user; for work without
     * one, such as a job.
     *
     * @param R what [block] returns.
     * @param tenant the name of the tenant.
     * @param block makes the calls.
     * @return what [block] returns.
     * @since 1.0.0
     */
    public suspend fun <R> asItself(tenant: String, block: suspend () -> R): R =
        withContext(OwnTenant(tenant)) { block() }

    internal suspend fun tokenFor(audience: String): String? = tokens.tokenFor(audience)?.reveal()

    /**
     * Shows nothing about a caller.
     *
     * @return the session as text.
     * @since 1.0.0
     */
    override fun toString(): String = "AuthGuardSession"
}
