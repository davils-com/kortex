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

package com.davils.kortex.addon.authservice.internal.passkey

import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ACCOUNT: String = "account"
private const val ID_COLUMN: String = "credential"
private const val COUNTER: String = "counter"
private const val BACKED_UP: String = "backed"
private const val AT: String = "at"

internal class Passkeys(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun add(account: Uuid, passkey: Passkey, label: String, at: Instant): Boolean {
        val added = statement(
            "insert into kortex_auth.passkeys " +
                "(tenant, credential, account, label, public_key, counter, is_backed_up, created_at) " +
                "values (:tenant, :credential, :account, :label, :key, :counter, :backed, :at) on conflict do nothing",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = ID_COLUMN, value = passkey.credential.toByteArray())
            uuid(name = ACCOUNT, value = account)
            text(name = "label", value = label)
            bytes(name = "key", value = passkey.publicKey.toByteArray())
            long(name = COUNTER, value = passkey.counter)
            boolean(name = BACKED_UP, value = passkey.isBackedUp)
            instant(name = AT, value = at)
        }
        return with(transaction) { execute(added).bind() == 1L }
    }

    suspend fun find(credential: ByteString): StoredPasskey? {
        val found = statement(
            "select account, credential, public_key, counter, is_backed_up from kortex_auth.passkeys " +
                "where tenant = :tenant and credential = :credential for update",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = ID_COLUMN, value = credential.toByteArray())
        }
        return with(transaction) { single(found, ::passkeyOf).bind() }
    }

    suspend fun credentials(account: Uuid): List<ByteString> {
        val found = statement(
            "select credential from kortex_auth.passkeys " +
                "where tenant = :tenant and account = :account order by created_at",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) { query(found) { row -> ByteString(row[ID_COLUMN, SqlType.Bytea]) }.bind() }
    }

    suspend fun list(account: Uuid): List<ListedPasskey> {
        val found = statement(
            "select credential, label, is_backed_up, created_at, used_at from kortex_auth.passkeys " +
                "where tenant = :tenant and account = :account order by created_at",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        return with(transaction) {
            query(found) { row ->
                ListedPasskey(
                    credential = ByteString(row[ID_COLUMN, SqlType.Bytea]),
                    label = row["label", SqlType.Text],
                    isBackedUp = row["is_backed_up", SqlType.Bool],
                    createdAt = row["created_at", SqlType.Timestamptz],
                    usedAt = row.getOrNull("used_at", SqlType.Timestamptz),
                )
            }.bind()
        }
    }

    suspend fun use(passkey: Passkey, at: Instant) {
        val used = statement(
            "update kortex_auth.passkeys set counter = :counter, is_backed_up = :backed, used_at = :at " +
                "where tenant = :tenant and credential = :credential",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = ID_COLUMN, value = passkey.credential.toByteArray())
            long(name = COUNTER, value = passkey.counter)
            boolean(name = BACKED_UP, value = passkey.isBackedUp)
            instant(name = AT, value = at)
        }
        with(transaction) { execute(used).bind() }
    }

    suspend fun remove(account: Uuid, credential: ByteString): Boolean {
        val removed = statement(
            "delete from kortex_auth.passkeys " +
                "where tenant = :tenant and account = :account and credential = :credential",
        ) {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
            bytes(name = ID_COLUMN, value = credential.toByteArray())
        }
        return with(transaction) { execute(removed).bind() == 1L }
    }

    private fun passkeyOf(row: Row): StoredPasskey {
        val passkey = Passkey(
            credential = ByteString(row[ID_COLUMN, SqlType.Bytea]),
            publicKey = ByteString(row["public_key", SqlType.Bytea]),
            counter = row[COUNTER, SqlType.Int8],
            isBackedUp = row["is_backed_up", SqlType.Bool],
        )
        return StoredPasskey(row[ACCOUNT, SqlType.Uuid], passkey)
    }
}
