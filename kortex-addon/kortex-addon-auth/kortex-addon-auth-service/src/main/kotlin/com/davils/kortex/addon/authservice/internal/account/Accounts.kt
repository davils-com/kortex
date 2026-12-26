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

package com.davils.kortex.addon.authservice.internal.account

import com.davils.kortex.addon.authservice.internal.password.StoredPassword
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.batch
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ACCOUNT: String = "account"
private const val KIND: String = "kind"
private const val LOOKUP: String = "lookup"
private const val STATE: String = "state"
private const val HASH: String = "hash"
private const val PEPPER: String = "pepper"
private const val AT: String = "at"
private const val ACCOUNTS: String = "select a.id, a.state, p.hash, p.pepper from kortex_auth.accounts a " +
    "left join kortex_auth.passwords p on p.tenant = a.tenant and p.account = a.id"

internal class Accounts(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun add(account: NewAccount, at: Instant) {
        val added = statement(
            "insert into kortex_auth.accounts (tenant, id, state, created_at, updated_at) " +
                "values (:tenant, :account, :state, :at, :at)",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account.id)
            text(name = STATE, value = account.state.stored)
            instant(name = AT, value = at)
        }
        val identified = batch(
            "insert into kortex_auth.identifiers (tenant, account, kind, value, lookup, created_at) " +
                "values (:tenant, :account, :kind, :value, :lookup, :at)",
        ) {
            account.identifiers.forEach { identifier ->
                add {
                    uuid(name = TENANT, value = tenant)
                    uuid(name = ACCOUNT, value = account.id)
                    text(name = KIND, value = identifier.kind.stored)
                    text(name = "value", value = identifier.value)
                    text(name = LOOKUP, value = identifier.lookup)
                    instant(name = AT, value = at)
                }
            }
        }
        with(transaction) {
            execute(added).bind()
            batch(identified).bind()
        }
        account.password?.let { password -> changePassword(account = account.id, password = password, at = at) }
    }

    suspend fun get(account: Uuid): FoundAccount? {
        val found = statement("$ACCOUNTS where a.tenant = :tenant and a.id = :account") {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) { single(found, ::accountOf).bind() }
    }

    suspend fun find(identifier: Identifier): FoundAccount? {
        val found = statement(
            "$ACCOUNTS join kortex_auth.identifiers i on a.tenant = i.tenant and a.id = i.account " +
                "where i.tenant = :tenant and i.kind = :kind and i.lookup = :lookup " +
                "and (i.kind = 'username' or i.verified_at is not null)",
        ) {
            uuid(name = TENANT, value = tenant)
            text(name = KIND, value = identifier.kind.stored)
            text(name = LOOKUP, value = identifier.lookup)
        }
        return with(transaction) { single(found, ::accountOf).bind() }
    }

    suspend fun owner(identifier: Identifier): Uuid? = find(identifier)?.id

    suspend fun verify(account: Uuid, identifier: Identifier, at: Instant): Boolean {
        val verified = statement(
            "update kortex_auth.identifiers set verified_at = :at where tenant = :tenant and account = :account " +
                "and kind = :kind and lookup = :lookup and verified_at is null",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = KIND, value = identifier.kind.stored)
            text(name = LOOKUP, value = identifier.lookup)
            instant(name = AT, value = at)
        }
        return with(transaction) { execute(verified).bind() == 1L }
    }

    suspend fun changeState(account: Uuid, from: Set<AccountState>, to: AccountState, at: Instant): Boolean {
        val changed = statement(
            "update kortex_auth.accounts set state = :state, version = version + 1, updated_at = :at " +
                "where tenant = :tenant and id = :account and state = any (:states)",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = STATE, value = to.stored)
            texts(name = "states", value = from.map(AccountState::stored))
            instant(name = AT, value = at)
        }
        return with(transaction) { execute(changed).bind() == 1L }
    }

    suspend fun lookups(account: Uuid): List<String> {
        val found = statement(
            "select lookup from kortex_auth.identifiers where tenant = :tenant and account = :account",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) { query(found) { row -> row[LOOKUP, SqlType.Text] }.bind() }
    }

    suspend fun identifiers(account: Uuid): List<ListedIdentifier> {
        val found = statement(
            "select kind, value, verified_at from kortex_auth.identifiers " +
                "where tenant = :tenant and account = :account order by created_at, kind",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) {
            query(found) { row ->
                val kind = row[KIND, SqlType.Text]
                ListedIdentifier(
                    kind = IdentifierKind.entries.first { known -> known.stored == kind },
                    value = row["value", SqlType.Text],
                    isVerified = row.getOrNull("verified_at", SqlType.Timestamptz) != null,
                )
            }.bind()
        }
    }

    suspend fun name(account: Uuid): String {
        val first = identifiers(account).minByOrNull { identifier -> identifier.kind }
        return first?.value.orEmpty()
    }

    suspend fun email(account: Uuid): String? {
        val found = statement(
            "select lookup from kortex_auth.identifiers where tenant = :tenant and account = :account " +
                "and kind = 'email' and verified_at is not null order by verified_at limit 1",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) { single(found) { row -> row[LOOKUP, SqlType.Text] }.bind() }
    }

    suspend fun holds(account: Uuid, password: StoredPassword): Boolean {
        val held = statement(
            "select from kortex_auth.passwords where tenant = :tenant and account = :account and hash = :hash " +
                "for update",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = HASH, value = password.hash)
        }
        return with(transaction) { single(held) { }.bind() } != null
    }

    suspend fun changePassword(account: Uuid, password: StoredPassword, at: Instant) {
        val changed = statement(
            "insert into kortex_auth.passwords (tenant, account, hash, pepper, changed_at) " +
                "values (:tenant, :account, :hash, :pepper, :at) on conflict (tenant, account) do update " +
                "set hash = excluded.hash, pepper = excluded.pepper, changed_at = excluded.changed_at",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = HASH, value = password.hash)
            text(name = PEPPER, value = password.pepper)
            instant(name = AT, value = at)
        }
        with(transaction) { execute(changed).bind() }
    }

    private fun accountOf(row: Row): FoundAccount {
        val hash = row.getOrNull(HASH, SqlType.Text)
        val password = hash?.let { found -> StoredPassword(hash = found, pepper = row[PEPPER, SqlType.Text]) }
        val state = AccountState.of(row[STATE, SqlType.Text])
        return FoundAccount(id = row["id", SqlType.Uuid], state = state, password = password)
    }
}
