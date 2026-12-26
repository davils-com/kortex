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

package com.davils.kortex.addon.authservice.internal.token

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.flatMap
import com.davils.kore.core.outcome.mapFailure
import com.davils.kortex.addon.authservice.ClientAuthentication
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.agent.Actor
import com.davils.kortex.addon.authservice.internal.client.ClientChecks
import com.davils.kortex.addon.authservice.internal.client.ClientProof
import com.davils.kortex.addon.authservice.internal.grant.Grant
import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kortex.addon.authservice.internal.grant.RefreshToken
import com.davils.kortex.addon.authservice.internal.key.KeyChain
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.OAuthErrorCode
import com.davils.kortex.addon.authservice.internal.oauth.OAuthFault
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.jose.jwt.JwtClaims

internal class TokenDesk(
    private val owner: Tenant,
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: TokenRules,
    sessions: SessionRules,
    keys: KeyChain,
) {
    private val checks: ClientChecks = ClientChecks(tools, rules.issuerOf(owner))
    private val reader: TokenReader = TokenReader(tenant = owner, rules = rules, keys = keys, crypto = tools.crypto)
    private val renewal: Renewal = Renewal(tenant = owner.id, tools = tools, rules = rules, sessions = sessions)
    private val liveness: Liveness = Liveness(tenant = owner.id, rules = sessions, clock = tools.clock)
    private val exchange: Exchange = Exchange(reader, liveness)
    private val signer: TokenSigner = TokenSigner(tenant = owner, tools = tools, rules = rules, keys = keys)
    private val grantings: List<Granting> = listOf(
        CodeGranting(tenant = owner.id, tools = tools, renewal = renewal),
        RefreshGranting(tenant = owner.id, tools = tools, renewal = renewal),
        ClientGranting(),
        ExchangeGranting(exchange),
    )

    suspend fun issue(proof: ClientProof, parameters: Parameters): Outcome<TokenAnswer, OAuthFault> {
        val issued = authenticated(proof) { client -> issued(client, parameters) }
        return issued.flatMap { tokens -> Outcome.Success(signer.sign(tokens)) }
    }

    suspend fun act(actor: Actor, token: String?, audience: String): Outcome<TokenAnswer, OAuthFault> {
        val holder = holderOf(actor = actor, token = token, audience = audience)
        return holder.flatMap { found -> Outcome.Success(signer.sign(IssuedTokens(found))) }
    }

    suspend fun introspect(proof: ClientProof, parameters: Parameters): Outcome<Introspected?, OAuthFault> =
        authenticated(proof) { client ->
            val isConfidential = client.authentication != ClientAuthentication.None
            val found = introspected(client, parameters["token"].orEmpty())
            Outcome.Success(found).takeIf { isConfidential } ?: Outcome.Failure(OAuthFault.refusedClient)
        }

    suspend fun revoke(proof: ClientProof, parameters: Parameters): Outcome<Unit, OAuthFault> =
        authenticated(proof) { client ->
            val token = parameters["token"].orEmpty()
            val grant = grantOf(client, token)
            if (grant != null) Grants(this, owner.id).end(grant.id, tools.clock.now())
            Outcome.Success(Unit).takeIf { token.count { found -> found == '.' } == 0 } ?: Outcome.Failure(signed)
        }

    suspend fun read(token: String): Outcome<JwtClaims?, OAuthFault> {
        val claims = reader.read(token, setOf(rules.issuerOf(owner))) ?: return Outcome.Success(null)
        val alive = database.read(owner.id) { claims.takeIf { found -> liveness.isAlive(this, found) } }
        return alive.mapFailure { OAuthFault.unavailable }
    }

    private suspend fun holderOf(actor: Actor, token: String?, audience: String): Outcome<Holder, OAuthFault> {
        val audiences = setOf(audience)
        if (token != null) return exchanged(actor = actor, token = token, audiences = audiences)
        val own = Outcome.Success(ownOf(actor, audiences))
        return own.takeIf { audience in actor.targets } ?: Outcome.Failure(Scopes.foreign)
    }

    private suspend fun exchanged(actor: Actor, token: String, audiences: Set<String>): Outcome<Holder, OAuthFault> {
        val exchanged = database.read(owner.id) {
            exchange.exchanged(transaction = this, actor = actor, token = token, audiences = audiences)
        }
        return exchanged.mapFailure { OAuthFault.unavailable }.flatMap { outcome -> outcome }
    }

    private fun ownOf(actor: Actor, audiences: Set<String>): Holder = Holder(
        subject = actor.id,
        client = actor.id,
        scopes = setOf(Scopes.EVERYTHING),
        audiences = audiences,
    )

    private suspend fun Transaction.issued(
        client: OAuthClient,
        parameters: Parameters,
    ): Outcome<IssuedTokens, OAuthFault> {
        val granting = grantings.firstOrNull { found -> found.kind.reference == parameters["grant_type"] }
        val isAllowed = granting != null && granting.kind in client.grants
        if (isAllowed) return granting.grant(this, client, parameters)
        return Outcome.Failure(unsupported.takeIf { granting == null } ?: unauthorized)
    }

    private suspend fun Transaction.grantOf(client: OAuthClient, text: String): Grant? {
        val token = RefreshToken.parseOrNull(text) ?: return null
        val grant = Grants(this, owner.id).find(token.grant, tools.clock.now())
        val isOwn = grant?.client == client.id && grant.refresh == tools.tokens.digestOf(token.secret)
        return grant.takeIf { isOwn }
    }

    private suspend fun Transaction.introspected(client: OAuthClient, text: String): Introspected? {
        val grant = grantOf(client, text) ?: return accessOf(client, text)
        return Introspected(
            subject = "${grant.account}",
            client = grant.client,
            scopes = grant.scopes,
            expiresAt = grant.expiresAt,
            session = "${grant.session}",
        )
    }

    private suspend fun Transaction.accessOf(client: OAuthClient, text: String): Introspected? {
        val claims = reader.read(text, client.audiences + client.id + rules.issuerOf(owner)) ?: return null
        val issuedTo = claims.told(Claims.CLIENT)
        val isOwn = client.id == issuedTo || client.id in claims.audience
        val isTold = isOwn && liveness.isAlive(this, claims)
        val found = Introspected(
            subject = claims.told(Claims.SUBJECT),
            client = issuedTo,
            scopes = claims.scopes(),
            expiresAt = claims.expiresAt,
            audiences = claims.audience,
            session = claims.text(Claims.SESSION),
        )
        return found.takeIf { isTold }
    }

    private suspend fun <T> authenticated(
        proof: ClientProof,
        block: suspend Transaction.(OAuthClient) -> Outcome<T, OAuthFault>,
    ): Outcome<T, OAuthFault> {
        val answered = database.write(owner.id) { proven(proof, block) }
        return answered.mapFailure { OAuthFault.unavailable }.flatMap { outcome -> outcome }
    }

    private suspend fun <T> Transaction.proven(
        proof: ClientProof,
        block: suspend Transaction.(OAuthClient) -> Outcome<T, OAuthFault>,
    ): Outcome<T, OAuthFault> {
        val client = checks.authenticate(transaction = this, tenant = owner.id, proof = proof)
            ?: return Outcome.Failure(OAuthFault.refusedClient)
        return block(client)
    }

    private companion object {
        private val unsupported: OAuthFault =
            OAuthFault(OAuthErrorCode.UnsupportedGrantType, "The grant_type is not known")
        private val unauthorized: OAuthFault =
            OAuthFault(OAuthErrorCode.UnauthorizedClient, "The client may not get tokens this way")
        private val signed: OAuthFault =
            OAuthFault(OAuthErrorCode.UnsupportedTokenType, "An access token ends by itself; end the session instead")
    }
}
