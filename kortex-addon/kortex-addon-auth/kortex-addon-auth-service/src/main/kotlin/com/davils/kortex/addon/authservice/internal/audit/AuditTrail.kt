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

package com.davils.kortex.addon.authservice.internal.audit

import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.serialization.json.Json
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class AuditTrail(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun page(filter: AuditFilter): List<AuditRecord> {
        val listed = statement(
            "select id, at, action, outcome, account, network, details from kortex_auth.audit " +
                "where tenant = :tenant and (cast(:account as uuid) is null or account = :account " +
                "or details ->> 'subject' = 'user:' || cast(:account as text) " +
                "or details ->> 'account' = cast(:account as text)) " +
                "and (cast(:action as text) is null or action = :action) " +
                "and (cast(:from as timestamptz) is null or at >= :from) " +
                "and (cast(:before as timestamptz) is null or at < :before " +
                "or (at = :before and id < cast(:last as uuid))) order by at desc, id desc limit :limit",
        ) {
            uuid(name = "tenant", value = tenant)
            uuid(name = "account", value = filter.account)
            text(name = "action", value = filter.action)
            instant(name = "from", value = filter.from)
            instant(name = "before", value = filter.before)
            uuid(name = "last", value = filter.beforeId)
            int(name = "limit", value = filter.limit)
        }
        return with(transaction) { query(listed, ::recordOf).bind() }
    }

    suspend fun trim(before: Instant): Long {
        val trimmed = statement("select kortex_auth.trim_audit(:tenant, :before) as trimmed") {
            uuid(name = "tenant", value = tenant)
            instant(name = "before", value = before)
        }
        return with(transaction) { single(trimmed) { row -> row["trimmed", SqlType.Int8] }.bind() } ?: 0
    }

    private fun recordOf(row: Row): AuditRecord = AuditRecord(
        id = row["id", SqlType.Uuid],
        at = row["at", SqlType.Timestamptz],
        entry = AuditEntry(
            action = row["action", SqlType.Text],
            outcome = row["outcome", SqlType.Text],
            account = row.getOrNull("account", SqlType.Uuid),
            network = row.getOrNull("network", SqlType.Text),
            details = Json.decodeFromString(row["details", SqlType.Jsonb]),
        ),
    )
}
