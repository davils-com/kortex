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

import com.davils.kortex.addon.authservice.GrantKind
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.internal.audit.Audit
import com.davils.kortex.addon.authservice.internal.audit.AuditEntry
import com.davils.kortex.addon.authservice.internal.grant.Grant
import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kortex.addon.authservice.internal.grant.RefreshToken
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlin.uuid.Uuid

private const val REUSED: String = "token.reuse"

internal class Renewal(
    private val tenant: Uuid,
    private val tools: Toolbox,
    private val rules: TokenRules,
    private val sessions: SessionRules,
) {
    suspend fun first(transaction: Transaction, client: OAuthClient, grant: Grant): SecretText? =
        client.takeIf { GrantKind.RefreshToken in client.grants }?.let { next(transaction, grant) }

    suspend fun next(transaction: Transaction, grant: Grant): SecretText {
        val at = tools.clock.now()
        val secret = tools.tokens.next()
        val digest = tools.tokens.digestOf(secret)
        Grants(transaction, tenant).refreshWith(id = grant.id, digest = digest, idlesAt = at + rules.idle)
        if (!grant.isOffline) {
            val _ = sessionsOf(transaction).touch(grant.session, at)
        }
        return RefreshToken(grant.id, secret).written()
    }

    suspend fun end(transaction: Transaction, grant: Grant) {
        val at = tools.clock.now()
        val _ = Grants(transaction, tenant).end(grant.id, at)
        val _ = sessionsOf(transaction).end(id = grant.session, account = grant.account, at = at)
        val entry = AuditEntry(
            action = REUSED,
            outcome = "ended",
            account = grant.account,
            network = null,
            details = mapOf("client" to grant.client),
        )
        Audit(transaction = transaction, tenant = tenant, ids = tools.ids).add(entry, at)
    }

    private fun sessionsOf(transaction: Transaction): Sessions =
        Sessions(transaction = transaction, tenant = tenant, rules = sessions)
}
