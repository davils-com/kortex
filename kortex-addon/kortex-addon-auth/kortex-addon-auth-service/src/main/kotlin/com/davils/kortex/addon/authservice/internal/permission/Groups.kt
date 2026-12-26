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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ID: String = "id"
private const val NAME: String = "name"
private const val AT: String = "at"
private const val ACCOUNT: String = "account"
private const val AFTER: String = "after"
private const val LIMIT: String = "limit"

internal class Groups(private val transaction: Transaction, private val owner: Uuid) {
    suspend fun page(after: Uuid?, limit: Int): List<Group> {
        val listed = statement(
            "select id, name from kortex_auth.groups where tenant = :tenant and id > :after order by id limit :limit",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = AFTER, value = after ?: Uuid.NIL)
            int(name = LIMIT, value = limit)
        }
        return with(transaction) { query(listed, ::groupOf).bind() }
    }

    suspend fun find(id: Uuid): Group? {
        val found = statement("select id, name from kortex_auth.groups where tenant = :tenant and id = :id") {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = id)
        }
        return with(transaction) { single(found, ::groupOf).bind() }
    }

    suspend fun of(account: Uuid): List<Uuid> {
        val listed = statement(
            "select group_id from kortex_auth.members where tenant = :tenant and account = :account order by group_id",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) { query(listed) { row -> row["group_id", SqlType.Uuid] }.bind() }
    }

    suspend fun isTaken(group: Group): Boolean {
        val taken = statement(
            "select from kortex_auth.groups where tenant = :tenant and name = :name and id <> :id",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = group.id)
            text(name = NAME, value = group.name)
        }
        return with(transaction) { single(taken) { }.bind() } != null
    }

    suspend fun put(group: Group, at: Instant) {
        val put = statement(
            "insert into kortex_auth.groups (tenant, id, name, created_at, updated_at) " +
                "values (:tenant, :id, :name, :at, :at) on conflict (tenant, id) do update " +
                "set name = excluded.name, updated_at = excluded.updated_at",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = group.id)
            text(name = NAME, value = group.name)
            instant(name = AT, value = at)
        }
        with(transaction) { execute(put).bind() }
    }

    suspend fun remove(id: Uuid): Boolean {
        val removed = statement("delete from kortex_auth.groups where tenant = :tenant and id = :id") {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = id)
        }
        return with(transaction) { execute(removed).bind() } == 1L
    }

    suspend fun members(id: Uuid, after: Uuid?, limit: Int): List<Uuid> {
        val listed = statement(
            "select account from kortex_auth.members where tenant = :tenant and group_id = :id " +
                "and account > :after order by account limit :limit",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = id)
            uuid(name = AFTER, value = after ?: Uuid.NIL)
            int(name = LIMIT, value = limit)
        }
        return with(transaction) { query(listed) { row -> row[ACCOUNT, SqlType.Uuid] }.bind() }
    }

    suspend fun join(id: Uuid, account: Uuid, at: Instant): Boolean {
        val joined = statement(
            "insert into kortex_auth.members (tenant, group_id, account, created_at) " +
                "values (:tenant, :id, :account, :at) on conflict do nothing",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = id)
            uuid(name = ACCOUNT, value = account)
            instant(name = AT, value = at)
        }
        return with(transaction) { execute(joined).bind() } == 1L
    }

    suspend fun leave(id: Uuid, account: Uuid): Boolean {
        val left = statement(
            "delete from kortex_auth.members where tenant = :tenant and group_id = :id and account = :account",
        ) {
            uuid(name = TENANT, value = owner)
            uuid(name = ID, value = id)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) { execute(left).bind() } == 1L
    }

    private fun groupOf(row: Row): Group = Group(id = row[ID, SqlType.Uuid], name = row[NAME, SqlType.Text])
}
