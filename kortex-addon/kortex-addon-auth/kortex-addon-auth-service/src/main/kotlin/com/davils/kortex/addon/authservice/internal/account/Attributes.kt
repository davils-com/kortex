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

import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.batch
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ACCOUNT: String = "account"
private const val NAME: String = "name"
private const val VALUE: String = "value"
private const val SEALED: String = "sealed"

internal class Attributes(
    private val transaction: Transaction,
    private val tenant: Uuid,
    private val account: Uuid,
) {
    suspend fun save(attributes: List<Attribute>, at: Instant) {
        if (attributes.isEmpty()) return
        val saved = batch(
            "insert into kortex_auth.attributes (tenant, account, name, value, sealed, digest, updated_at) " +
                "values (:tenant, :account, :name, :value, :sealed, :digest, :at) " +
                "on conflict (tenant, account, name) do update set value = excluded.value, " +
                "sealed = excluded.sealed, digest = excluded.digest, updated_at = excluded.updated_at",
        ) {
            attributes.forEach { attribute ->
                add {
                    uuid(name = TENANT, value = tenant)
                    uuid(name = ACCOUNT, value = account)
                    text(name = NAME, value = attribute.name)
                    json(name = VALUE, value = attribute.value)
                    bytes(name = SEALED, value = attribute.sealed?.toByteArray())
                    bytes(name = "digest", value = attribute.digest?.toByteArray())
                    instant(name = "at", value = at)
                }
            }
        }
        with(transaction) { batch(saved).bind() }
    }

    suspend fun taken(attributes: List<Attribute>): List<String> {
        val unique = attributes.filter { attribute -> attribute.digest != null }
        return unique.filter { attribute -> isTaken(attribute) }.map(Attribute::name)
    }

    private suspend fun isTaken(attribute: Attribute): Boolean {
        val found = statement(
            "select account from kortex_auth.attributes " +
                "where tenant = :tenant and name = :name and digest = :digest and account <> :account",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            text(name = NAME, value = attribute.name)
            bytes(name = "digest", value = attribute.digest?.toByteArray())
        }
        return with(transaction) { single(found) { }.bind() } != null
    }

    suspend fun load(): List<Attribute> {
        val found = statement(
            "select name, value, sealed from kortex_auth.attributes " +
                "where tenant = :tenant and account = :account order by name",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) { query(found, ::attributeOf).bind() }
    }

    private fun attributeOf(row: Row): Attribute = Attribute(
        name = row[NAME, SqlType.Text],
        value = row.getOrNull(VALUE, SqlType.Jsonb),
        sealed = row.getOrNull(SEALED, SqlType.Bytea)?.let { bytes -> ByteString(bytes) },
    )
}
