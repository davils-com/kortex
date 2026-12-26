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

package com.davils.kortex.addon.authservice.internal.login

import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val DIGEST: String = "digest"
private const val ACCOUNT: String = "account"
private const val AT: String = "at"
private const val PURPOSE: String = "purpose"
private const val MOST_FAILURES: Int = 5
private const val COLUMNS: String = "t.digest, t.account, t.methods, t.challenge, t.expires_at"
private const val OPEN: String = "t.tenant = :tenant and t.digest = :digest and t.purpose = :purpose " +
    "and t.expires_at > :at and t.failures < $MOST_FAILURES and (t.account is null or exists (" +
    "select from kortex_auth.accounts a where a.tenant = t.tenant and a.id = t.account and a.state = 'active'))"

internal class Attempts(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun begin(attempt: Attempt, at: Instant) {
        val begun = statement(
            "insert into kortex_auth.attempts (tenant, digest, account, purpose, methods, challenge, " +
                "created_at, expires_at) " +
                "values (:tenant, :digest, :account, :purpose, :methods, :challenge, :at, :expires)",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = attempt.digest.toByteArray())
            uuid(name = ACCOUNT, value = attempt.account)
            text(name = PURPOSE, value = attempt.purpose.stored)
            texts(name = "methods", value = attempt.methods.map(Method::reference))
            bytes(name = "challenge", value = attempt.challenge.toByteArray())
            instant(name = AT, value = at)
            instant(name = "expires", value = attempt.expiresAt)
        }
        with(transaction) { execute(begun).bind() }
    }

    suspend fun take(digest: ByteString, purpose: AttemptPurpose, at: Instant): Attempt? = found(
        sql = "update kortex_auth.attempts t set failures = failures + 1 where $OPEN returning $COLUMNS",
        digest = digest,
        purpose = purpose,
        at = at,
    )

    suspend fun peek(digest: ByteString, purpose: AttemptPurpose, at: Instant): Attempt? = found(
        sql = "select $COLUMNS from kortex_auth.attempts t where $OPEN",
        digest = digest,
        purpose = purpose,
        at = at,
    )

    private suspend fun found(sql: String, digest: ByteString, purpose: AttemptPurpose, at: Instant): Attempt? {
        val found = statement(sql) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            text(name = PURPOSE, value = purpose.stored)
            instant(name = AT, value = at)
        }
        return with(transaction) { single(found) { row -> attemptOf(row, purpose) }.bind() }
    }

    suspend fun finish(digest: ByteString): Boolean {
        val finished = statement("delete from kortex_auth.attempts where tenant = :tenant and digest = :digest") {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
        }
        return with(transaction) { execute(finished).bind() == 1L }
    }

    suspend fun abandon(account: Uuid) {
        val abandoned = statement("delete from kortex_auth.attempts where tenant = :tenant and account = :account") {
            uuid(name = TENANT, value = tenant)
            uuid(name = ACCOUNT, value = account)
        }
        with(transaction) { execute(abandoned).bind() }
    }

    private fun attemptOf(row: Row, purpose: AttemptPurpose): Attempt = Attempt(
        digest = ByteString(row[DIGEST, SqlType.Bytea]),
        account = row.getOrNull(ACCOUNT, SqlType.Uuid),
        purpose = purpose,
        methods = row["methods", SqlType.TextArray].map(Method::of).toSet(),
        challenge = ByteString(row["challenge", SqlType.Bytea]),
        expiresAt = row["expires_at", SqlType.Timestamptz],
    )
}
