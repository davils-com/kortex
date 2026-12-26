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

package com.davils.kortex.addon.authservice.internal.authorization

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.grant.Code
import com.davils.kortex.addon.authservice.internal.grant.Codes
import com.davils.kortex.addon.authservice.internal.grant.Grant
import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.Addresses
import com.davils.kortex.addon.authservice.internal.oauth.OAuthErrorCode
import com.davils.kortex.addon.authservice.internal.oauth.Scopes
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Duration
import kotlin.time.Instant

internal class Approvals(
    private val transaction: Transaction,
    private val tenant: Tenant,
    private val tools: Toolbox,
    private val rules: TokenRules,
    private val pending: PendingAuthorization,
) {
    private val client = pending.client
    private val request = pending.request

    suspend fun needOf(session: Session, at: Instant): Need? {
        val oldest = at - (request.maximumAge ?: Duration.INFINITE)
        val isForced = Prompts.LOGIN in request.prompts && session.authenticatedAt < pending.createdAt
        val isStale = isForced || session.authenticatedAt < oldest
        val demanded = maxOf(
            a = request.assurance ?: Assurance.Single,
            b = Assurance.Multiple.takeIf { client.isSecondFactorRequired } ?: Assurance.Single,
        )
        return Need.Login.takeIf { isStale }
            ?: Need.Factor.takeUnless { session.assurance.satisfies(demanded) }
            ?: Need.Consent.takeUnless { hasConsent(session) }
    }

    suspend fun allow(session: Session, at: Instant) {
        val consents = Consents(transaction = transaction, tenant = tenant.id, account = session.account)
        consents.give(client = client.id, scopes = request.scopes, at = at)
    }

    suspend fun approve(session: Session, at: Instant): String {
        val isOffline = Scopes.OFFLINE in request.scopes
        val expiresAt = (at + rules.offline).takeIf { isOffline } ?: session.expiresAt
        val grant = Grant(
            id = tools.ids.next(),
            client = client.id,
            account = session.account,
            session = session.id,
            isOffline = isOffline,
            scopes = request.scopes,
            audiences = request.audiences,
            assurance = session.assurance,
            methods = session.methods,
            authenticatedAt = session.authenticatedAt,
            expiresAt = expiresAt,
        )
        Grants(transaction, tenant.id).add(grant = grant, at = at, idlesAt = minOf(a = at + rules.idle, b = expiresAt))
        val token = tools.tokens.next()
        val code = Code(
            grant = grant.id,
            redirect = request.redirect,
            challenge = request.challenge,
            nonce = request.nonce,
        )
        val digest = tools.tokens.digestOf(token)
        Codes(transaction, tenant.id).add(code = code, digest = digest, expiresAt = at + rules.code)
        return token.reveal { text -> returning(listOf("code" to text.concatToString())) }
    }

    fun refuse(code: OAuthErrorCode): String = returning(listOf("error" to code.code))

    private fun returning(answer: List<Pair<String, String>>): String {
        val state = listOf("state" to request.state, "iss" to rules.issuerOf(tenant))
        return Addresses.with(request.redirect, answer + state)
    }

    private suspend fun hasConsent(session: Session): Boolean {
        val isAsked = Prompts.CONSENT in request.prompts
        val consents = Consents(transaction = transaction, tenant = tenant.id, account = session.account)
        return !isAsked && (client.isTrusted || consents.covers(client.id, request.scopes))
    }
}
