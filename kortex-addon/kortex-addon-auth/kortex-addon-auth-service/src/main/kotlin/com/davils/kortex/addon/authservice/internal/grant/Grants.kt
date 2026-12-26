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

package com.davils.kortex.addon.authservice.internal.grant

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ID: String = "id"
private const val ACCOUNT: String = "account"
private const val SESSION: String = "session"
private const val CLIENT: String = "client"
private const val SCOPES: String = "scopes"
private const val AUDIENCES: String = "audiences"
private const val ASSURANCE: String = "assurance"
private const val METHODS: String = "methods"
private const val AT: String = "at"
private const val IDLES: String = "idles"
private const val REFRESH: String = "refresh_digest"
private const val END: String =
    "update kortex_auth.grants set ended_at = :at where tenant = :tenant and ended_at is null"

internal class Grants(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun add(grant: Grant, at: Instant, idlesAt: Instant) {
        val added = statement(
            "insert into kortex_auth.grants (tenant, id, client, account, session, is_offline, scopes, audiences, " +
                "assurance, methods, authenticated_at, created_at, idles_at, expires_at) values (:tenant, :id, " +
                ":client, :account, :session, :offline, :scopes, :audiences, :assurance, :methods, :authenticated, " +
                ":at, :idles, :expires)",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ID, value = grant.id)
            text(name = CLIENT, value = grant.client)
            uuid(name = ACCOUNT, value = grant.account)
            uuid(name = SESSION, value = grant.session)
            boolean(name = "offline", value = grant.isOffline)
            texts(name = SCOPES, value = grant.scopes.toList())
            texts(name = AUDIENCES, value = grant.audiences.toList())
            text(name = ASSURANCE, value = grant.assurance.reference)
            texts(name = METHODS, value = grant.methods.map(Method::reference))
            instant(name = "authenticated", value = grant.authenticatedAt)
            instant(name = AT, value = at)
            instant(name = IDLES, value = idlesAt)
            instant(name = "expires", value = grant.expiresAt)
        }
        with(transaction) { execute(added).bind() }
    }

    suspend fun find(id: Uuid, at: Instant): Grant? {
        val found = statement(
            "select g.id, g.client, g.account, g.session, g.is_offline, g.scopes, g.audiences, g.assurance, " +
                "g.methods, g.authenticated_at, g.expires_at, g.refresh_digest from kortex_auth.grants g " +
                "join kortex_auth.accounts a on a.tenant = g.tenant and a.id = g.account and a.state = 'active' " +
                "join kortex_auth.clients c on c.tenant = g.tenant and c.id = g.client and c.state = 'active' " +
                "where g.tenant = :tenant and g.id = :id and g.ended_at is null and g.expires_at > :at " +
                "and g.idles_at > :at and (g.is_offline or exists (select from kortex_auth.sessions s " +
                "where s.tenant = g.tenant and s.id = g.session and s.ended_at is null and s.idles_at > :at " +
                "and s.expires_at > :at)) for update of g",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ID, value = id)
            instant(name = AT, value = at)
        }
        return with(transaction) { single(found, ::grantOf).bind() }
    }

    suspend fun isAlive(id: Uuid, at: Instant): Boolean {
        val found = statement(
            "select from kortex_auth.grants g join kortex_auth.clients c on c.tenant = g.tenant and c.id = g.client " +
                "and c.state = 'active' where g.tenant = :tenant and g.id = :id and g.ended_at is null " +
                "and g.expires_at > :at",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ID, value = id)
            instant(name = AT, value = at)
        }
        return with(transaction) { single(found) { }.bind() } != null
    }

    suspend fun refreshWith(id: Uuid, digest: ByteString, idlesAt: Instant) {
        val renewed = statement(
            "update kortex_auth.grants set refresh_digest = :digest, idles_at = least(:idles, expires_at) " +
                "where tenant = :tenant and id = :id",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ID, value = id)
            bytes(name = "digest", value = digest.toByteArray())
            instant(name = IDLES, value = idlesAt)
        }
        with(transaction) { execute(renewed).bind() }
    }

    suspend fun end(id: Uuid, at: Instant): Boolean {
        val ended = statement("$END and id = :id") {
            uuid(name = TENANT, value = tenant)
            uuid(name = ID, value = id)
            instant(name = AT, value = at)
        }
        return with(transaction) { execute(ended).bind() == 1L }
    }

    suspend fun endOfSession(session: Uuid, at: Instant) {
        val ended = statement("$END and session = :session and not is_offline") {
            uuid(name = TENANT, value = tenant)
            uuid(name = SESSION, value = session)
            instant(name = AT, value = at)
        }
        with(transaction) { execute(ended).bind() }
    }

    suspend fun endOfClient(client: String, account: Uuid, at: Instant): Boolean {
        val ended = statement("$END and client = :client and account = :account") {
            uuid(name = TENANT, value = tenant)
            text(name = CLIENT, value = client)
            uuid(name = ACCOUNT, value = account)
            instant(name = AT, value = at)
        }
        return with(transaction) { execute(ended).bind() > 0 }
    }

    suspend fun endOfAccount(account: Uuid, except: Uuid?, at: Instant) {
        val ended = statement("$END and account = :account and session is distinct from :except") {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            uuid(name = "except", value = except)
            instant(name = AT, value = at)
        }
        with(transaction) { execute(ended).bind() }
    }

    private fun grantOf(row: Row): Grant = Grant(
        id = row[ID, SqlType.Uuid],
        client = row[CLIENT, SqlType.Text],
        account = row[ACCOUNT, SqlType.Uuid],
        session = row[SESSION, SqlType.Uuid],
        isOffline = row["is_offline", SqlType.Bool],
        scopes = row[SCOPES, SqlType.TextArray].toSet(),
        audiences = row[AUDIENCES, SqlType.TextArray].toSet(),
        assurance = checkNotNull(Assurance.of(row[ASSURANCE, SqlType.Text])),
        methods = row[METHODS, SqlType.TextArray].map(Method::of).toSet(),
        authenticatedAt = row["authenticated_at", SqlType.Timestamptz],
        expiresAt = row["expires_at", SqlType.Timestamptz],
        refresh = row.getOrNull(REFRESH, SqlType.Bytea)?.let { digest -> ByteString(digest) },
    )
}
