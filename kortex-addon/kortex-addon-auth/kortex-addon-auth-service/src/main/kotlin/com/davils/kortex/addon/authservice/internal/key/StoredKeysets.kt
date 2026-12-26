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

package com.davils.kortex.addon.authservice.internal.key

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.keyset.store.KeysetRepository
import com.davils.krypt.keyset.store.StoredKeyset
import kotlinx.io.bytestring.ByteString
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val NAME: String = "name"
private const val REVISION: String = "revision"
private const val SEALED: String = "sealed"

internal class StoredKeysets(private val database: TenantDatabase, private val owner: Uuid) : KeysetRepository {
    override suspend fun load(name: String): StoredKeyset? {
        val found = statement(
            "select revision, sealed from kortex_auth.keysets where tenant = :tenant and name = :name",
        ) {
            uuid(name = TENANT, value = owner)
            text(name = NAME, value = name)
        }
        return answered(
            database.read(owner) {
                single(found) { row ->
                    StoredKeyset(row[REVISION, SqlType.Int8], ByteString(row[SEALED, SqlType.Bytea]))
                }.bind()
            },
        )
    }

    override suspend fun store(name: String, keyset: StoredKeyset, expectedRevision: Long?): Boolean =
        answered(database.write(owner) { stored(name = name, keyset = keyset, expected = expectedRevision) })

    override suspend fun delete(name: String): Boolean {
        val deleted = statement("delete from kortex_auth.keysets where tenant = :tenant and name = :name") {
            uuid(name = TENANT, value = owner)
            text(name = NAME, value = name)
        }
        return answered(database.write(owner) { execute(deleted).bind() == 1L })
    }

    private suspend fun Transaction.stored(name: String, keyset: StoredKeyset, expected: Long?): Boolean {
        val added = "insert into kortex_auth.keysets (tenant, name, revision, sealed) " +
            "select :tenant, :name, :revision, :sealed where :expected::bigint is null " +
            "on conflict (tenant, name) do nothing"
        val replaced = "update kortex_auth.keysets set revision = :revision, sealed = :sealed " +
            "where tenant = :tenant and name = :name and revision = :expected::bigint"
        val stored = statement(added.takeIf { expected == null } ?: replaced) {
            uuid(name = TENANT, value = owner)
            text(name = NAME, value = name)
            long(name = REVISION, value = keyset.revision)
            long(name = "expected", value = expected)
            bytes(name = SEALED, value = keyset.encrypted.toByteArray())
        }
        return execute(stored).bind() == 1L
    }

    private fun <T> answered(outcome: Outcome<T, DatabaseFailure>): T = when (outcome) {
        is Outcome.Success -> outcome.value
        is Outcome.Failure -> error("The database did not answer: ${outcome.failure}")
    }
}
