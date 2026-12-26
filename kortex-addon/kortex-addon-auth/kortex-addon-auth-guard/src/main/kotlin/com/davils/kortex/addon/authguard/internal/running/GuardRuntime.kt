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

package com.davils.kortex.addon.authguard.internal.running

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kontinuity.core.Environment
import com.davils.kontinuity.core.environment
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.authguard.AuthGuardConfiguration
import com.davils.kortex.addon.authguard.AuthGuardEvent
import com.davils.kortex.addon.authguard.AuthGuardSession
import com.davils.kortex.addon.authguard.api.client.AgentsChangeClient
import com.davils.kortex.addon.authguard.api.client.AgentsPermissionClient
import com.davils.kortex.addon.authguard.api.client.AgentsTenantClient
import com.davils.kortex.addon.authguard.api.client.AgentsTokenClient
import com.davils.kortex.addon.authguard.internal.change.ChangePages
import com.davils.kortex.addon.authguard.internal.change.Freshness
import com.davils.kortex.addon.authguard.internal.change.Watch
import com.davils.kortex.addon.authguard.internal.permission.Judge
import com.davils.kortex.addon.authguard.internal.permission.RightsBook
import com.davils.kortex.addon.authguard.internal.permission.Verdicts
import com.davils.kortex.addon.authguard.internal.tenant.TenantBook
import com.davils.kortex.addon.authguard.internal.token.AgentTokens
import com.davils.kortex.addon.authguard.internal.token.Decisions
import com.davils.kortex.addon.authguard.internal.token.TokenChecks
import com.davils.kortex.addon.authguard.permission.Permissions
import com.davils.kortex.addon.authguard.shared.ClientAddresses
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.network.client.ServiceClients
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.primitive.Crypto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import com.davils.krypt.core.environment as cryptoEnvironment

private val patience: Duration = 3.seconds

internal class GuardRuntime(private val settings: AuthGuardConfiguration) : HealthIndicator {
    private val announced: HeldEvents<AuthGuardEvent> = HeldEvents(AuthGuardEvent.TOPIC)
    private val opened: CompletableDeferred<OpenGuard> = CompletableDeferred()

    private val declared: CompletableDeferred<Declaration> = CompletableDeferred()

    suspend fun guard(): OpenGuard = opened.await()

    override suspend fun check(): Health {
        val isCurrent = opened.isCompleted && opened.await().watch.address != null
        return Health.Up.takeIf { isCurrent } ?: Health.down(ReasonCode.CheckFailed)
    }

    fun open(context: AddonContext, clients: ServiceClients): AuthGuardSession {
        val model = settings.model
        val api = clients.overMesh(model.service) { timeout = Timeout(request = patience) }
        val environment = environmentOf(context)
        val crypto = Crypto(cryptoEnvironment { clock = context.clock })
        val book = TenantBook(
            client = AgentsTenantClient(api),
            webKeys = JsonWebKeys(crypto),
            outage = model.outageTime,
            environment = environment,
        )
        val checks = TokenChecks(
            crypto = crypto,
            book = book,
            audience = model.audience ?: context.host.name,
            environment = environment,
        )
        val tokens = AgentTokens(client = AgentsTokenClient(api), crypto = crypto, environment = environment)
        val freshness = Freshness()
        val watch = Watch(
            pages = ChangePages(AgentsChangeClient(api))::since,
            clock = context.clock,
            timeSource = context.timeSource,
            outage = model.outageTime,
            freshness = freshness,
        ) { tenants ->
            tenants.forEach { tenant -> book.refresh(tenant) }
            tokens.forget()
        }
        val guard = OpenGuard(
            watch = watch,
            checks = checks,
            tokens = tokens,
            decisions = Decisions(context.meters),
            clock = context.clock,
            judge = Judge(
                catalog = settings.catalog,
                book = RightsBook(
                    client = AgentsPermissionClient(api),
                    freshness = freshness,
                    outage = model.outageTime,
                    environment = environment,
                ),
                watch = watch,
                clock = context.clock,
                criticalOutage = minOf(a = model.criticalOutageTime, b = model.outageTime),
            ),
            verdicts = Verdicts(context.meters, announced::send),
            addresses = ClientAddresses(model.proxies.mapNotNull(IpNetwork::parseOrNull)),
        )
        val _ = declared.complete(Declaration(AgentsPermissionClient(api), settings.catalog))
        val _ = opened.complete(guard)
        return AuthGuardSession(clients = clients, tokens = tokens, permissions = Permissions(::guard))
    }

    fun begin(context: AddonContext) {
        announced.follow(context)
        val _ = context.scope.launch { follow(guard().watch, declared.await()) }
    }

    private suspend fun follow(watch: Watch, declaration: Declaration) {
        var isKnown = false
        while (true) {
            val _ = attempted { watch.renew() }
            val isCurrent = watch.address != null
            val changed = when (isCurrent) {
                true -> AuthGuardEvent.Current
                false -> AuthGuardEvent.Outdated
            }
            if (isCurrent != isKnown) announced.send(changed)
            if (isCurrent && !isKnown) declaration.repeat()
            if (isCurrent && !declaration.declare()) announced.send(AuthGuardEvent.CatalogRefused)
            isKnown = isCurrent
            delay(settings.model.updateTime)
        }
    }

    private fun environmentOf(context: AddonContext): Environment = environment {
        timeSource = context.timeSource
        tracer = context.tracer
        entropy(context.entropy)
        meters(context.meters)
        scope(context.scope)
    }
}
