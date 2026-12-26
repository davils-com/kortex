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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authservice

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authservice.internal.running.AuthRuntime
import com.davils.kortex.addon.authservice.internal.running.log
import com.davils.kortex.addon.authservice.internal.web.AccessAuthorizer
import com.davils.kortex.addon.authservice.internal.web.Endpoints
import com.davils.kortex.addon.authservice.internal.web.SessionAuthorizer
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.job.JobDefinitions
import com.davils.kortex.addon.job.Jobs
import com.davils.kortex.addon.job.jobDefinition
import com.davils.kortex.addon.postgres.Postgres
import com.davils.kortex.core.extension.explained
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.logging.EventLogs
import com.davils.kortex.network.server.AuthorizerContribution
import com.davils.kortex.network.server.CallAuthorizers
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.every
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val ID: String = "com.davils.kortex.auth"
private val DELIVERY: Duration = 5.seconds
private val DELIVERY_TIMEOUT: Duration = 5.minutes
private val CLEANING: Duration = 10.minutes
private val CLEANING_JITTER: Duration = 1.minutes
private val everywhere: Set<Exposure> = setOf(Exposure.Public, Exposure.Mesh)

/**
 * The accounts of the users of a service and their login; its instance is [AuthSession].
 *
 * ```kotlin
 * install(Postgres) { postgres.applyTo(this) }
 * install(Jobs)
 * install(Server) { server.applyTo(this) }
 * install(Auth) { auth.applyTo(this) }
 * ```
 *
 * The addon serves the operations of `auth.yaml` below `/auth/{tenant}` on the public listener: registration, login
 * with a password and a second factor or with a passkey, a new password, and the pages of a user. A frontend of its own
 * shows them.
 *
 * - **Tenants.** Every account belongs to one. The database separates them once more with row security, so the start is
 *   refused when the role of the service is a superuser or bypasses it.
 * - **Browsers.** A session is a cookie that no script can read and no other site can send. A call that changes
 *   something needs the origin of a frontend of [AuthPartyModel.origins].
 * - **Passwords.** They are hashed with PBKDF2 over an HMAC with a key that is not in the database. Wrong ones slow the
 *   account and the network down on every instance; an account is never locked for good, and an unknown one answers
 *   like a known one.
 * - **Applications.** `oauth.yaml` makes every tenant a provider of OAuth 2.1 and OpenID Connect at
 *   `/auth/{tenant}`, on the public listener and in the mesh. An app sends its user to `authorize`, the frontend signs
 *   them in, and the app exchanges the code it gets with PKCE for tokens. A refresh token works once: an app renews
 *   its tokens one call after the other, because a second use ends the session of the user.
 * - **Administrators.** `auth-admin.yaml` lets the users with a role for it manage the users, the roles and the
 *   settings of their tenant and read its audit trail, on the listeners of [AuthAdministrationModel.exposures]. The
 *   first owner comes with a code of [AuthAdministrationModel.owners] or [AuthSession.issueOwnerCode].
 * - **Agents.** `agents.yaml` tells the agents with the addon `AuthGuard` the keys of a tenant and what ended, on the
 *   mesh only, and gives the agents of [AuthModel.agents] tokens to call each other with.
 * - **Messages.** They are written with what they tell about and sent by a job, at least once, for a day at most.
 * - **Scale.** An instance keeps no state, so any number of them can serve the same users.
 *
 * @since 1.0.0
 */
public val Auth: Addon<AuthBuilder, AuthConfiguration, AuthSession> =
    createAddon(id = ID, configuration = ::AuthBuilder) {
        val settings = configuration
        val postgres = requires(Postgres)
        val _ = requires(Jobs)
        val _ = requires(Server)
        val files = listOfNotNull(settings.model.knownPasswords).map { requires(FileSystem) }
        val checks = declare(RegistrationChecks)
        val runtime = AuthRuntime(settings) { checks.values.value.map { extension -> extension.value } }
        val routes = Endpoints.of(runtime::desks, runtime.networks)
        extend(Routes, RouteContribution(setOf(Exposure.Public), routes))
        val authorizer = SessionAuthorizer(runtime::desks)
        extend(CallAuthorizers, AuthorizerContribution(SessionAuthorizer.SCHEME, authorizer, everywhere))
        extend(Routes, RouteContribution(everywhere, Endpoints.oauth(runtime::desks, runtime.networks)))
        extend(Routes, RouteContribution(setOf(Exposure.Mesh), Endpoints.agents(runtime::agents)))
        val administered = settings.model.administration.exposures
        val administration = Endpoints.administration(runtime::desks, runtime.networks)
        if (administered.isNotEmpty()) extend(Routes, RouteContribution(administered, administration))
        val access = AccessAuthorizer(runtime::desks)
        extend(CallAuthorizers, AuthorizerContribution(AccessAuthorizer.SCHEME, access, everywhere))
        extend(
            HealthIndicators,
            IndicatorContribution(name = settings.indicator, indicator = runtime, impact = settings.impact),
        )
        extend(EventLogs, EventLog(AuthEvent.TOPIC) { event -> log(event) })
        extend(
            JobDefinitions,
            jobDefinition(JobId("auth-messages"), every(DELIVERY)) {
                isExclusive = false
                timeout = DELIVERY_TIMEOUT
                action { runtime.deliver() }
            },
        )
        extend(
            JobDefinitions,
            jobDefinition(JobId("auth-cleaning"), every(CLEANING)) {
                isExclusive = false
                jitter = CLEANING_JITTER
                action { runtime.clean() }
            },
        )
        extend(
            JobDefinitions,
            jobDefinition(JobId("auth-keys"), every(CLEANING)) {
                isExclusive = false
                jitter = CLEANING_JITTER
                action { runtime.rotate() }
            },
        )
        started { runtime.begin(this) }
        start {
            explained {
                val mounted = files.firstOrNull()?.get()
                runtime.open(context = this, postgres = postgres.get(), files = mounted)
            }
        }
    }
