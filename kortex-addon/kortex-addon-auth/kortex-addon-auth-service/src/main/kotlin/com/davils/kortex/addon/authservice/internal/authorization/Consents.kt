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

import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ACCOUNT: String = "account"
private const val CLIENT: String = "client"
private const val SCOPES: String = "scopes"
private const val MOST_LISTED: Int = 1_000

internal class Consents(private val transaction: Transaction, private val tenant: Uuid, private val account: Uuid) {
    suspend fun covers(client: String, scopes: Set<String>): Boolean {
        val found = statement(
            "select from kortex_auth.consents where tenant = :tenant and account = :account and client = :client " +
                "and scopes @> :scopes",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = CLIENT, value = client)
            texts(name = SCOPES, value = scopes.toList())
        }
        return with(transaction) { single(found) { }.bind() } != null
    }

    suspend fun applications(at: Instant): List<Application> {
        val listed = statement(
            "with used as (" +
                "select client, scopes, granted_at as since from kortex_auth.consents " +
                "where tenant = :tenant and account = :account " +
                "union all select client, scopes, created_at from kortex_auth.grants " +
                "where tenant = :tenant and account = :account and ended_at is null and idles_at > :at " +
                "and expires_at > :at) " +
                "select c.id, c.name, min(u.since) as since, array(select distinct s from used v, " +
                "unnest(v.scopes) s where v.client = c.id order by s) as scopes from used u " +
                "join kortex_auth.clients c on c.tenant = :tenant and c.id = u.client " +
                "group by c.id, c.name order by c.name, c.id limit $MOST_LISTED",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            instant(name = "at", value = at)
        }
        return with(transaction) {
            query(listed) { row ->
                Application(
                    id = row["id", SqlType.Text],
                    name = row["name", SqlType.Text],
                    scopes = row[SCOPES, SqlType.TextArray],
                    since = row["since", SqlType.Timestamptz],
                )
            }.bind()
        }
    }

    suspend fun withdraw(client: String): Boolean {
        val withdrawn = statement(
            "delete from kortex_auth.consents where tenant = :tenant and account = :account and client = :client",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = CLIENT, value = client)
        }
        return with(transaction) { execute(withdrawn).bind() == 1L }
    }

    suspend fun give(client: String, scopes: Set<String>, at: Instant) {
        val given = statement(
            "insert into kortex_auth.consents (tenant, account, client, scopes, granted_at) " +
                "values (:tenant, :account, :client, :scopes, :at) on conflict (tenant, account, client) do update " +
                "set scopes = array(select distinct unnest(consents.scopes || excluded.scopes)), " +
                "granted_at = excluded.granted_at",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = CLIENT, value = client)
            texts(name = SCOPES, value = scopes.toList())
            instant(name = "at", value = at)
        }
        with(transaction) { execute(given).bind() }
    }
}
