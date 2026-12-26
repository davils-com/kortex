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

package com.davils.kortex.addon.authservice.internal.session

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ACCOUNT: String = "account"
private const val DIGEST: String = "digest"
private const val AT: String = "at"
private const val ASSURANCE: String = "assurance"
private const val METHODS: String = "methods"
private const val IDLES: String = "idles"
private const val MOST_LISTED: Int = 1_000
private const val ALIVE: String = "ended_at is null and idles_at > :at and expires_at > :at"

internal class Sessions(
    private val transaction: Transaction,
    private val tenant: Uuid,
    private val rules: SessionRules,
) {
    suspend fun open(session: Session, digest: ByteString, device: String?) {
        val at = session.authenticatedAt
        val opened = statement(
            "insert into kortex_auth.sessions (tenant, id, account, digest, assurance, methods, authenticated_at, " +
                "created_at, seen_at, idles_at, expires_at, device) values (:tenant, :id, :account, :digest, " +
                ":assurance, :methods, :at, :at, :at, :idles, :expires, :device)",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = "id", value = session.id)
            uuid(name = ACCOUNT, value = session.account)
            bytes(name = DIGEST, value = digest.toByteArray())
            text(name = ASSURANCE, value = session.assurance.reference)
            texts(name = METHODS, value = session.methods.map(Method::reference))
            instant(name = AT, value = at)
            instant(name = IDLES, value = minOf(a = at + rules.idle, b = session.expiresAt))
            instant(name = "expires", value = session.expiresAt)
            text(name = "device", value = device)
        }
        with(transaction) { execute(opened).bind() }
    }

    suspend fun resume(digest: ByteString, at: Instant): Session? {
        val resumed = statement(
            "update kortex_auth.sessions s set seen_at = :at, idles_at = least(:idles, s.expires_at) " +
                "from kortex_auth.accounts a where s.tenant = :tenant and s.digest = :digest and $ALIVE " +
                "and a.tenant = s.tenant and a.id = s.account and a.state = 'active' " +
                "returning s.id, s.account, s.assurance, s.methods, s.authenticated_at, s.expires_at",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            instant(name = AT, value = at)
            instant(name = IDLES, value = at + rules.idle)
        }
        return with(transaction) { single(resumed, ::sessionOf).bind() }
    }

    suspend fun raise(session: Session, methods: Set<Method>, assurance: Assurance, at: Instant): Session? {
        val raised = statement(
            "update kortex_auth.sessions set authenticated_at = :at, methods = :methods, assurance = :assurance " +
                "where tenant = :tenant and id = :id and account = :account and $ALIVE " +
                "returning id, account, assurance, methods, authenticated_at, expires_at",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = "id", value = session.id)
            uuid(name = ACCOUNT, value = session.account)
            text(name = ASSURANCE, value = assurance.reference)
            texts(name = METHODS, value = methods.map(Method::reference))
            instant(name = AT, value = at)
        }
        return with(transaction) { single(raised, ::sessionOf).bind() }
    }

    suspend fun list(account: Uuid, at: Instant): List<ListedSession> {
        val listed = statement(
            "select id, account, assurance, methods, authenticated_at, expires_at, seen_at, device " +
                "from kortex_auth.sessions where tenant = :tenant and account = :account and $ALIVE " +
                "order by seen_at desc limit $MOST_LISTED",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            instant(name = AT, value = at)
        }
        return with(transaction) {
            query(listed) { row ->
                ListedSession(
                    session = sessionOf(row),
                    seenAt = row["seen_at", SqlType.Timestamptz],
                    device = row.getOrNull("device", SqlType.Text),
                )
            }.bind()
        }
    }

    suspend fun isAlive(id: Uuid, at: Instant): Boolean {
        val found = statement("select from kortex_auth.sessions where tenant = :tenant and id = :id and $ALIVE") {
            uuid(name = TENANT, value = tenant)
            uuid(name = "id", value = id)
            instant(name = AT, value = at)
        }
        return with(transaction) { single(found) { }.bind() } != null
    }

    suspend fun touch(id: Uuid, at: Instant): Boolean {
        val touched = statement(
            "update kortex_auth.sessions set seen_at = :at, idles_at = least(:idles, expires_at) " +
                "where tenant = :tenant and id = :id and $ALIVE",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = "id", value = id)
            instant(name = AT, value = at)
            instant(name = IDLES, value = at + rules.idle)
        }
        return with(transaction) { execute(touched).bind() == 1L }
    }

    suspend fun end(id: Uuid, account: Uuid, at: Instant): Boolean {
        val ended = statement(
            "update kortex_auth.sessions set ended_at = :at " +
                "where tenant = :tenant and account = :account and id = :id and ended_at is null",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            uuid(name = "id", value = id)
            instant(name = AT, value = at)
        }
        val isEnded = with(transaction) { execute(ended).bind() == 1L }
        if (isEnded) Grants(transaction, tenant).endOfSession(id, at)
        return isEnded
    }

    suspend fun endAll(account: Uuid, except: Uuid?, at: Instant): Long {
        val ended = statement(
            "update kortex_auth.sessions set ended_at = :at where tenant = :tenant and account = :account " +
                "and ended_at is null and id is distinct from :except",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            uuid(name = "except", value = except)
            instant(name = AT, value = at)
        }
        Grants(transaction, tenant).endOfAccount(account = account, except = except, at = at)
        return with(transaction) { execute(ended).bind() }
    }

    private fun sessionOf(row: Row): Session = Session(
        id = row["id", SqlType.Uuid],
        account = row[ACCOUNT, SqlType.Uuid],
        assurance = checkNotNull(Assurance.of(row[ASSURANCE, SqlType.Text])),
        methods = row[METHODS, SqlType.TextArray].map(Method::of).toSet(),
        authenticatedAt = row["authenticated_at", SqlType.Timestamptz],
        expiresAt = row["expires_at", SqlType.Timestamptz],
    )
}
