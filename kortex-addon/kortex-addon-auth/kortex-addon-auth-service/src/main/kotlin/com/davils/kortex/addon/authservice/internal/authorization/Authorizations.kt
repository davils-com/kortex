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

import com.davils.kortex.addon.authservice.internal.client.Clients
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val DIGEST: String = "digest"
private const val CLIENT: String = "client"
private const val PUSHED: String = "pushed"
private const val AT: String = "at"
private const val VALID: String =
    "tenant = :tenant and digest = :digest and is_pushed = :pushed and expires_at > :at"

internal class Authorizations(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun add(pending: PendingAuthorization, digest: ByteString, isPushed: Boolean, lifetime: Duration) {
        val added = statement(
            "insert into kortex_auth.authorizations (tenant, digest, client, is_pushed, request, created_at, " +
                "expires_at) values (:tenant, :digest, :client, :pushed, :request, :at, :expires)",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            text(name = CLIENT, value = pending.client.id)
            boolean(name = PUSHED, value = isPushed)
            json(name = "request", value = Json.encodeToString(pending.request))
            instant(name = AT, value = pending.createdAt)
            instant(name = "expires", value = pending.createdAt + lifetime)
        }
        with(transaction) { execute(added).bind() }
    }

    suspend fun find(digest: ByteString, at: Instant): PendingAuthorization? = found(
        sql = "select client, request, created_at from kortex_auth.authorizations where $VALID for update",
        digest = digest,
        isPushed = false,
        at = at,
    )

    suspend fun takePushed(digest: ByteString, at: Instant): PendingAuthorization? = found(
        sql = "delete from kortex_auth.authorizations where $VALID returning client, request, created_at",
        digest = digest,
        isPushed = true,
        at = at,
    )

    suspend fun remove(digest: ByteString) {
        val removed = statement("delete from kortex_auth.authorizations where tenant = :tenant and digest = :digest") {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
        }
        with(transaction) { execute(removed).bind() }
    }

    private suspend fun found(sql: String, digest: ByteString, isPushed: Boolean, at: Instant): PendingAuthorization? {
        val found = statement(sql) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            boolean(name = PUSHED, value = isPushed)
            instant(name = AT, value = at)
        }
        val row = with(transaction) {
            single(found) { row ->
                val request = Json.decodeFromString<AuthorizationRequest>(row["request", SqlType.Jsonb])
                Triple(row[CLIENT, SqlType.Text], request, row["created_at", SqlType.Timestamptz])
            }.bind()
        }
        val client = row?.let { (id, _, _) -> Clients(transaction, tenant).find(id) }
        return client?.let { owner ->
            PendingAuthorization(client = owner, request = row.second, createdAt = row.third)
        }
    }
}
