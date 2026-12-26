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

package com.davils.kortex.addon.authservice.internal.message

import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Instant

private const val TENANT: String = "tenant"
private const val PLACE: String = "tenant = :tenant and id = :id"

internal class MessageQueue(private val transaction: Transaction) {
    suspend fun take(limit: Int, at: Instant, lease: Duration): List<QueuedMessage> {
        val taken = statement(
            "with due as (select m.tenant, m.id, t.slug, t.name from kortex_auth.messages m " +
                "join kortex_auth.tenants t on t.id = m.tenant where m.due_at <= :at " +
                "order by m.due_at limit :limit for update of m skip locked) " +
                "update kortex_auth.messages m set attempts = m.attempts + 1, due_at = :until from due " +
                "where m.tenant = due.tenant and m.id = due.id " +
                "returning m.tenant, m.id, m.kind, m.sealed, m.attempts, m.created_at, due.slug, due.name",
        ) {
            instant(name = "at", value = at)
            int(name = "limit", value = limit)
            instant(name = "until", value = at + lease)
        }
        return with(transaction) {
            query(taken) { row ->
                QueuedMessage(
                    tenant = row[TENANT, SqlType.Uuid],
                    id = row["id", SqlType.Uuid],
                    kind = row["kind", SqlType.Text],
                    sealed = ByteString(row["sealed", SqlType.Bytea]),
                    attempts = row["attempts", SqlType.Int4],
                    createdAt = row["created_at", SqlType.Timestamptz],
                    slug = row["slug", SqlType.Text],
                    name = row["name", SqlType.Text],
                )
            }.bind()
        }
    }

    suspend fun remove(message: QueuedMessage) {
        val removed = statement("delete from kortex_auth.messages where $PLACE") {
            uuid(name = TENANT, value = message.tenant)
            uuid(name = "id", value = message.id)
        }
        with(transaction) { execute(removed).bind() }
    }

    suspend fun postpone(message: QueuedMessage, until: Instant) {
        val postponed = statement("update kortex_auth.messages set due_at = :until where $PLACE") {
            instant(name = "until", value = until)
            uuid(name = TENANT, value = message.tenant)
            uuid(name = "id", value = message.id)
        }
        with(transaction) { execute(postponed).bind() }
    }
}
