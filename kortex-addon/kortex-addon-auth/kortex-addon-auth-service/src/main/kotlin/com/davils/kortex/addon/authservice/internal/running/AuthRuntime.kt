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

package com.davils.kortex.addon.authservice.internal.running

import com.davils.kaddon.core.addon.AddonContext
import com.davils.katalog.core.FileSystem
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.AuthConfiguration
import com.davils.kortex.addon.authservice.AuthEvent
import com.davils.kortex.addon.authservice.AuthModel
import com.davils.kortex.addon.authservice.AuthSession
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.RegistrationCheck
import com.davils.kortex.addon.authservice.TenantCreation
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.agent.AgentDesk
import com.davils.kortex.addon.authservice.internal.agent.ChangeLog
import com.davils.kortex.addon.authservice.internal.key.Rotation
import com.davils.kortex.addon.authservice.internal.key.SealingKms
import com.davils.kortex.addon.authservice.internal.key.SigningKeys
import com.davils.kortex.addon.authservice.internal.key.SigningRules
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.message.Deliveries
import com.davils.kortex.addon.authservice.internal.message.MessageSignals
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.passkey.RelyingParty
import com.davils.kortex.addon.authservice.internal.password.PasswordWork
import com.davils.kortex.addon.authservice.internal.password.Passwords
import com.davils.kortex.addon.authservice.internal.permission.AdminPermissions
import com.davils.kortex.addon.authservice.internal.permission.PolicyDesk
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import com.davils.kortex.addon.authservice.internal.secret.Sealing
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.store.AuthSchema
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.TenantDirectory
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleRule
import com.davils.kortex.addon.authservice.internal.web.Desks
import com.davils.kortex.addon.authservice.internal.web.Networks
import com.davils.kortex.addon.authservice.internal.web.Rulings
import com.davils.kortex.addon.postgres.PostgresSession
import com.davils.kortex.core.configuration.KeyRing
import com.davils.kortex.core.configuration.KeyRingRotation
import com.davils.kortex.core.configuration.RotationResult
import com.davils.kortex.core.extension.HeldEvents
import com.davils.kortex.core.extension.StartRefusedException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

internal class AuthRuntime(
    private val settings: AuthConfiguration,
    private val checks: () -> List<RegistrationCheck>,
) : HealthIndicator {
    private val model: AuthModel = settings.model
    private val announced: HeldEvents<AuthEvent> = HeldEvents(AuthEvent.TOPIC)
    private val signals: MessageSignals = MessageSignals(announced)
    private val opened: CompletableDeferred<OpenAuth> = CompletableDeferred()
    private val ring: MutableStateFlow<KeyRing?> = MutableStateFlow(null)
    private val refused: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())

    val networks: Networks = Networks(model.proxies.mapNotNull(IpNetwork::parseOrNull))

    override suspend fun check(): Health {
        val isTroubled = signals.isTroubled || refused.value.isNotEmpty()
        return Health.degraded(ReasonCode.StateMatched).takeIf { isTroubled } ?: Health.Up
    }

    suspend fun desks(): Desks = opened.await().desks

    suspend fun agents(): AgentDesk = opened.await().agents

    suspend fun deliver() {
        val delivered = opened.await().deliveries.deliverAll()
        check(delivered is Outcome.Success) { "The database did not answer" }
    }

    suspend fun clean() {
        val isClean = opened.await().cleaning.clean()
        check(isClean) { "The database did not answer" }
    }

    suspend fun rotate() {
        val isDone = opened.await().rotation.rotate()
        check(isDone) { "The keys of a tenant could not be changed" }
    }

    suspend fun open(context: AddonContext, postgres: PostgresSession, files: FileSystem?): AuthSession {
        postgres.migrate(AuthSchema.part, model.migration)
        val database = TenantDatabase(postgres.database)
        RoleCheck.check(database)
        val tools = toolbox(context)
        val known = knownPasswords(files)
        val rules = rulesOf(known)
        val directory = TenantDirectory(database, tools.clock)
        val session = AuthSession(database = database, tools = tools, directory = directory)
        model.tenants.forEach { (slug, name) -> provided(session, slug, name) }
        model.clients.forEach { (slug, clients) -> clients.forEach { client -> provided(session, slug, client) } }
        val keys = SigningKeys(
            database = database,
            kms = settings.tools.keyManagement ?: SealingKms(tools.sealing),
            rules = rules.tokens.signing,
            clock = tools.clock,
            crypto = tools.crypto,
        )
        val sender = settings.sender ?: Mailer(
            mailing = checkNotNull(settings.tools.mailing),
            template = settings.template,
            context = context,
        )
        val desks = Desks(
            directory = directory,
            database = database,
            tools = tools,
            keys = keys,
            alarm = { tenant -> announced.send(AuthEvent.EmergencyAccess(tenant)) },
            codes = settings.tools.ownerCodes,
        ) { rules }
        val policies = PolicyDesk(directory, database, tools.clock)
        val isDeclared = policies.declare(AdminPermissions.OWNER, AdminPermissions.catalog).getOrNull() == true
        if (!isDeclared) throw StartRefusedException("The permissions of the auth service cannot be stored")
        val changes = ChangeLog(
            database = database,
            clock = tools.clock,
            validity = AgentDesk.validityOf(rules.tokens),
        )
        val open = OpenAuth(
            session = session,
            desks = desks,
            agents = AgentDesk(
                desks = desks,
                rules = rules.tokens,
                changes = changes,
                policies = policies,
                agents = model.agents,
            ),
            deliveries = Deliveries(database = database, tools = tools, sender = sender, signals = signals),
            cleaning = Cleaning(database = database, clock = tools.clock, auditTime = model.administration.auditTime),
            rotation = Rotation(database = database, keys = keys) { tenant ->
                announced.send(AuthEvent.SigningKeysChanged("$tenant"))
            },
        )
        val _ = opened.complete(open)
        return session
    }

    fun begin(context: AddonContext) {
        announced.follow(context)
        val keys = settings.tools.keys
        val current = ring.value
        if (keys != null && current != null) {
            val _ = context.scope.launch {
                keys.follow(ring = current, report = { result -> report(keys.name, result) }) { next ->
                    ring.value = next
                }
            }
        }
        val mailing = settings.tools.mailing
        val tls = mailing?.tls ?: return
        val _ = context.scope.launch {
            mailing.rotation.follow(context = tls, report = { result -> report(MAIL, result) }) { identities, anchors ->
                tls.rotate(identities = identities.ifEmpty { null }, anchors = anchors)
            }
        }
    }

    private fun report(name: String, result: RotationResult) {
        val isRefused = result is RotationResult.Refused
        refused.value = refused.value - name + setOf(name).filter { isRefused }
        announced.send(eventOf(name, result) ?: return)
    }

    private fun eventOf(name: String, result: RotationResult): AuthEvent? = when (result) {
        is RotationResult.Rotated -> AuthEvent.MaterialRotated(name)
        is RotationResult.Refused -> AuthEvent.MaterialRefused(name = name, reason = "${result.failure}")
        RotationResult.Recovered -> null
    }

    private suspend fun toolbox(context: AddonContext): Toolbox {
        val crypto = settings.tools.crypto
        val first = loaded(checkNotNull(settings.tools.keys))
        val index = loaded(checkNotNull(settings.tools.index))
        ring.value = first
        val rings = { ring.value ?: first }
        val passwords = Passwords(
            crypto = crypto,
            work = PasswordWork(parallel = model.login.parallelism, waiting = model.login.queue),
            peppers = rings,
            decoy = Passwords.decoy(crypto, first.current),
        )
        return Toolbox(
            crypto = crypto,
            clock = context.clock,
            index = index.current,
            peppers = rings,
            passwords = passwords,
            sealing = Sealing(crypto, rings),
        )
    }

    private suspend fun loaded(rotation: KeyRingRotation): KeyRing = when (val ring = rotation.load()) {
        is Outcome.Success -> ring.value
        is Outcome.Failure -> throw StartRefusedException("The keys ${rotation.name} cannot be used: ${ring.failure}")
    }

    private suspend fun knownPasswords(files: FileSystem?): KnownPasswords {
        val crypto = settings.tools.crypto
        val path = model.knownPasswords ?: return KnownPasswords.none(crypto)
        val found = files ?: throw StartRefusedException("The list of known passwords needs the addon FileSystem")
        return KnownPasswords.read(crypto = crypto, files = found, path = path)
    }

    private suspend fun provided(session: AuthSession, slug: String, name: String) {
        val created = session.createTenant(slug, name)
        val isThere = created == TenantCreation.Created || created == TenantCreation.Taken
        if (!isThere) throw StartRefusedException("The tenant $slug cannot be created")
    }

    private suspend fun provided(session: AuthSession, slug: String, client: OAuthClient) {
        val put = session.putClient(slug, client)
        val isThere = put is Outcome.Success
        if (!isThere) throw StartRefusedException("The client ${client.id} of the tenant $slug cannot be created")
    }

    private fun tokensOf(): TokenRules {
        val tokens = model.tokens
        val home = model.party.origins.first()
        return TokenRules(
            address = tokens.address ?: home,
            loginPage = tokens.loginPage ?: "$home/login?tenant={tenant}#authorization={token}",
            home = home,
            access = tokens.accessTime,
            offline = tokens.offlineTime,
            signing = SigningRules(algorithm = tokens.algorithm, age = tokens.keyAge),
        )
    }

    private fun rulesOf(known: KnownPasswords): Rulings {
        val login = model.login
        val party = RelyingParty(
            id = model.party.id,
            name = model.party.name,
            origins = model.party.origins.toSet(),
            isUserVerificationRequired = model.party.isUserVerificationRequired,
        )
        val registration = model.registration
        return Rulings(
            login = LoginRules(
                party = party,
                account = ThrottleRule.accountOf(model.throttle),
                network = ThrottleRule.networkOf(model.throttle),
                message = ThrottleRule.messageOf(model.throttle),
                session = SessionRules(idle = login.idleTime, longest = login.longestTime),
                attemptLifetime = login.attemptTime,
                isSecondFactorRequired = login.isSecondFactorRequired,
                freshness = login.proofTime,
                totp = login.totp,
            ),
            registration = RegistrationRules(
                mode = registration.mode,
                identifiers = mapOf(
                    IdentifierKind.Username to registration.username,
                    IdentifierKind.Email to registration.email,
                    IdentifierKind.Phone to registration.phone,
                ),
                fields = registration.fields,
                verification = registration.confirmationTime,
                messages = ThrottleRule.messageOf(model.throttle),
                checks = checks,
            ),
            password = model.passwords,
            tokens = tokensOf(),
            isKnown = known::isKnown,
            isLeavingAllowed = model.administration.isLeavingAllowed,
        )
    }

    private companion object {
        private const val MAIL: String = "mail"
    }
}
