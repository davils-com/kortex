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

import com.davils.kortex.addon.authservice.internal.secret.Ids
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.serialization.json.Json
import kotlin.time.Instant
import kotlin.uuid.Uuid

internal class Audit(private val transaction: Transaction, private val tenant: Uuid, private val ids: Ids) {
    suspend fun add(entry: AuditEntry, at: Instant) {
        val added = statement(
            "insert into kortex_auth.audit (tenant, id, at, action, outcome, account, network, details) " +
                "values (:tenant, :id, :at, :action, :outcome, :account, :network, :details)",
        ) {
            uuid(name = "tenant", value = tenant)
            uuid(name = "id", value = ids.next())
            instant(name = "at", value = at)
            text(name = "action", value = entry.action)
            text(name = "outcome", value = entry.outcome)
            uuid(name = "account", value = entry.account)
            text(name = "network", value = entry.network)
            json(name = "details", value = Json.encodeToString(entry.details))
        }
        with(transaction) { execute(added).bind() }
    }
}
