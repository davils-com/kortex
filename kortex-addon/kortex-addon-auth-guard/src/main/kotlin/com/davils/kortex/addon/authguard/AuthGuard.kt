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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kortex.addon.authguard.internal.running.GuardRuntime
import com.davils.kortex.addon.authguard.internal.running.log
import com.davils.kortex.addon.authguard.internal.token.TokenAuthorizer
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.server.AuthorizerContribution
import com.davils.kortex.network.server.CallAuthorizers
import com.davils.kortex.network.server.Server

private const val ID: String = "com.davils.kortex.auth.guard"
private const val INDICATOR: String = "auth_guard"

/**
 * Checks the tokens of the users who call an agent; its instance is [AuthGuardSession].
 *
 * ```kotlin
 * install(Clients) { clients.applyTo(this) }
 * install(Server) { server.applyTo(this) }
 * install(AuthGuard) { service = "auth" }
 * ```
 *
 * Every operation whose OpenAPI document names the scheme `auth` then needs a token of the service with the addon
 * `Auth`, on every listener: the browser or the app of a user sends it to the public one, another agent to the mesh.
 *
 * ```yaml
 * security:
 *   - auth: [payment.refund]
 * components:
 *   securitySchemes:
 *     auth: { type: http, scheme: bearer, bearerFormat: JWT }
 * ```
 *
 * - **Checks.** The agent verifies the signature, the type, the issuer, the audience and the times by itself, with the
 *   keys it got over mutual TLS. A call of a user causes no call to the auth service.
 * - **Ends.** The agent asks every [AuthGuardModel.updateTime] which sessions, accounts and applications ended, so a
 *   user who signed out is out everywhere within seconds, not when the token expires.
 * - **Scopes.** What an operation demands has to be covered by a scope of the token: by one of the same name, by one
 *   it begins with, so that `payment` covers `payment.refund`, or by `permissions`, with which an application may do
 *   everything its user may.
 * - **Outage.** Without the auth service an agent goes on for [AuthGuardModel.outageTime], then it refuses every token
 *   with the error `temporarily_unavailable` and is not ready. One that never reached the auth service is not ready
 *   either.
 * - **Other agents.** [AuthGuardSession.api] calls another agent for the same user, with a token of its own.
 *
 * The addon needs the listener of a mesh certificate for its clients, no database and no secret.
 *
 * @since 1.0.0
 */
public val AuthGuard: Addon<AuthGuardBuilder, AuthGuardConfiguration, AuthGuardSession> =
    createAddon(id = ID, configuration = ::AuthGuardBuilder) {
        val settings = configuration
        val clients = requires(Clients)
        val _ = requires(Server)
        val runtime = GuardRuntime(settings)
        extend(CallAuthorizers, AuthorizerContribution(TokenAuthorizer.SCHEME, TokenAuthorizer(runtime::guard)))
        extend(
            HealthIndicators,
            IndicatorContribution(name = INDICATOR, indicator = runtime, impact = settings.impact),
        )
        extend(EventLogs, EventLog(AuthGuardEvent.TOPIC) { event -> log(event) })
        started { runtime.begin(this) }
        start { runtime.open(context = this, clients = clients.get()) }
    }
