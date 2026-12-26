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

package com.davils.kortex.addon.authservice.internal.factor

import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.statement.StatementBuilder
import com.davils.kostgres.core.statement.batch
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ACCOUNT: String = "account"
private const val DIGEST: String = "digest"
private const val PLACE: String = "tenant = :tenant and account = :account"

internal class Factors(
    private val transaction: Transaction,
    private val tenant: Uuid,
    private val account: Uuid,
) {
    suspend fun methods(): Set<Method> {
        val found = placed(
            "select exists (select from kortex_auth.authenticators where $PLACE " +
                "and confirmed_at is not null) as totp, " +
                "exists (select from kortex_auth.passkeys where $PLACE) as passkey, " +
                "exists (select from kortex_auth.recovery_codes where $PLACE and used_at is null) as recovery",
        )
        val methods = with(transaction) { single(found, ::methodsOf).bind() }.orEmpty()
        return methods.takeIf { offered -> offered.any { method -> method != Method.Recovery } }.orEmpty()
    }

    suspend fun authenticators(isConfirmed: Boolean): List<Authenticator> {
        val found = placed(
            "select id, sealed, digest, last_step from kortex_auth.authenticators " +
                "where $PLACE and (confirmed_at is not null) = :confirmed order by created_at",
        ) { boolean(name = "confirmed", value = isConfirmed) }
        return with(transaction) { query(found, ::authenticatorOf).bind() }
    }

    suspend fun list(): List<ListedFactor> {
        val found = placed(
            "select id, label, created_at from kortex_auth.authenticators " +
                "where $PLACE and confirmed_at is not null order by created_at",
        )
        return with(transaction) {
            query(found) { row ->
                ListedFactor(
                    id = row["id", SqlType.Uuid],
                    label = row["label", SqlType.Text],
                    createdAt = row["created_at", SqlType.Timestamptz],
                )
            }.bind()
        }
    }

    suspend fun recoveryLeft(): Int {
        val counted = placed(
            "select count(*) as left_over from kortex_auth.recovery_codes where $PLACE and used_at is null",
        )
        val left = with(transaction) { single(counted) { row -> row["left_over", SqlType.Int8] }.bind() }
        return left?.toInt() ?: 0
    }

    suspend fun add(authenticator: Authenticator, label: String, at: Instant) {
        val added = placed(
            "insert into kortex_auth.authenticators (tenant, account, id, label, sealed, digest, created_at) " +
                "values (:tenant, :account, :id, :label, :sealed, :digest, :at)",
        ) {
            uuid(name = "id", value = authenticator.id)
            text(name = "label", value = label)
            bytes(name = "sealed", value = authenticator.sealed.toByteArray())
            text(name = DIGEST, value = authenticator.digest.name.lowercase())
            instant(name = "at", value = at)
        }
        with(transaction) { execute(added).bind() }
    }

    suspend fun removePending() {
        val removed = placed("delete from kortex_auth.authenticators where $PLACE and confirmed_at is null")
        with(transaction) { execute(removed).bind() }
    }

    suspend fun remove(authenticator: Uuid): Boolean {
        val removed = placed("delete from kortex_auth.authenticators where $PLACE and id = :id") {
            uuid(name = "id", value = authenticator)
        }
        return with(transaction) { execute(removed).bind() == 1L }
    }

    suspend fun removeRecovery() {
        val removed = placed("delete from kortex_auth.recovery_codes where $PLACE")
        with(transaction) { execute(removed).bind() }
    }

    suspend fun use(authenticator: Uuid, step: Long, at: Instant): Boolean {
        val used = placed(
            "update kortex_auth.authenticators set last_step = :step, confirmed_at = coalesce(confirmed_at, :at) " +
                "where $PLACE and id = :id and (last_step is null or last_step < :step)",
        ) {
            uuid(name = "id", value = authenticator)
            long(name = "step", value = step)
            instant(name = "at", value = at)
        }
        return with(transaction) { execute(used).bind() == 1L }
    }

    suspend fun replaceRecovery(digests: List<ByteString>, pepper: String) {
        val added = batch(
            "insert into kortex_auth.recovery_codes (tenant, account, digest, pepper) " +
                "values (:tenant, :account, :digest, :pepper)",
        ) {
            digests.forEach { digest ->
                add {
                    uuid(name = TENANT, value = tenant)
                    uuid(name = ACCOUNT, value = account)
                    bytes(name = DIGEST, value = digest.toByteArray())
                    text(name = "pepper", value = pepper)
                }
            }
        }
        removeRecovery()
        with(transaction) { batch(added).bind() }
    }

    suspend fun useRecovery(digests: List<ByteString>, at: Instant): Boolean {
        val outcomes = digests.map { digest ->
            val used = placed(
                "update kortex_auth.recovery_codes set used_at = :at " +
                    "where $PLACE and digest = :digest and used_at is null",
            ) {
                bytes(name = DIGEST, value = digest.toByteArray())
                instant(name = "at", value = at)
            }
            with(transaction) { execute(used).bind() }
        }
        return outcomes.sum() == 1L
    }

    private fun placed(sql: String, bind: StatementBuilder.() -> Unit = {}): Statement = statement(sql) {
        uuid(name = TENANT, value = tenant)
        uuid(name = ACCOUNT, value = account)
        bind()
    }

    private fun methodsOf(row: Row): Set<Method> {
        val offered = listOf(Method.Totp to "totp", Method.Passkey to "passkey", Method.Recovery to "recovery")
        val present = offered.filter { (_, column) -> row[column, SqlType.Bool] }
        return present.map { (method, _) -> method }.toSet()
    }

    private fun authenticatorOf(row: Row): Authenticator {
        val digest = row[DIGEST, SqlType.Text]
        return Authenticator(
            id = row["id", SqlType.Uuid],
            sealed = ByteString(row["sealed", SqlType.Bytea]),
            digest = TotpDigest.entries.first { known -> known.name.equals(digest, ignoreCase = true) },
            lastStep = row.getOrNull("last_step", SqlType.Int8),
        )
    }
}
