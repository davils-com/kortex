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

package com.davils.kortex.addon.authservice.internal.administration

import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.StatementBuilder
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val COLUMNS: String =
    "a.id, a.state, a.created_at, (select i.value from kortex_auth.identifiers i where i.tenant = a.tenant " +
        "and i.account = a.id order by array_position(array['username', 'email', 'phone'], i.kind) limit 1) as name " +
        "from kortex_auth.accounts a where a.tenant = :tenant"

internal class AccountDirectory(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun page(state: AccountState?, after: Uuid?, limit: Int): List<ListedAccount> {
        val listed = statement(
            "select $COLUMNS and a.id > :after " +
                "and (cast(:state as text) is null or a.state = :state) order by a.id limit :limit",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = "after", value = after ?: Uuid.NIL)
            text(name = "state", value = state?.stored)
            int(name = "limit", value = limit)
        }
        return with(transaction) { query(listed, ::accountOf).bind() }
    }

    suspend fun find(account: Uuid): ListedAccount? {
        val found = statement("select $COLUMNS and a.id = :account") {
            placed(account)
        }
        return with(transaction) { single(found, ::accountOf).bind() }
    }

    suspend fun named(lookup: String): List<ListedAccount> {
        val listed = statement(
            "select $COLUMNS and a.id in (select n.account " +
                "from kortex_auth.identifiers n where n.tenant = :tenant and n.lookup = :lookup) order by a.id",
        ) {
            uuid(name = TENANT, value = tenant)
            text(name = "lookup", value = lookup)
        }
        return with(transaction) { query(listed, ::accountOf).bind() }
    }

    suspend fun remove(account: Uuid): Boolean {
        val removed = statement("delete from kortex_auth.accounts where tenant = :tenant and id = :account") {
            placed(account)
        }
        return with(transaction) { execute(removed).bind() } == 1L
    }

    suspend fun removeFactors(account: Uuid) {
        listOf("authenticators", "passkeys", "recovery_codes").forEach { table ->
            val removed = statement("delete from kortex_auth.$table where tenant = :tenant and account = :account") {
                placed(account)
            }
            with(transaction) { execute(removed).bind() }
        }
    }

    private fun StatementBuilder.placed(account: Uuid) {
        uuid(name = TENANT, value = tenant)
        uuid(name = "account", value = account)
    }

    private fun accountOf(row: Row): ListedAccount = ListedAccount(
        id = row["id", SqlType.Uuid],
        state = AccountState.of(row["state", SqlType.Text]),
        name = row.getOrNull("name", SqlType.Text),
        createdAt = row["created_at", SqlType.Timestamptz],
    )
}
