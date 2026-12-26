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

package com.davils.kortex.addon.authservice.internal.grant

import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val DIGEST: String = "digest"

internal class Codes(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun add(code: Code, digest: ByteString, expiresAt: Instant) {
        val added = statement(
            "insert into kortex_auth.codes (tenant, digest, grant_id, redirect, challenge, nonce, expires_at) " +
                "values (:tenant, :digest, :grant, :redirect, :challenge, :nonce, :expires)",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            uuid(name = "grant", value = code.grant)
            text(name = "redirect", value = code.redirect)
            text(name = "challenge", value = code.challenge)
            text(name = "nonce", value = code.nonce)
            instant(name = "expires", value = expiresAt)
        }
        with(transaction) { execute(added).bind() }
    }

    suspend fun redeem(digest: ByteString, at: Instant): RedeemedCode? {
        val redeemed = statement(
            "update kortex_auth.codes c set used_at = coalesce(c.used_at, :at) from (select digest, used_at " +
                "from kortex_auth.codes where tenant = :tenant and digest = :digest for update) o " +
                "where c.tenant = :tenant and c.digest = o.digest returning c.grant_id, c.redirect, c.challenge, " +
                "c.nonce, o.used_at is null as is_first, c.expires_at <= :at as is_expired",
        ) {
            uuid(name = TENANT, value = tenant)
            bytes(name = DIGEST, value = digest.toByteArray())
            instant(name = "at", value = at)
        }
        return with(transaction) {
            single(redeemed) { row ->
                val code = Code(
                    grant = row["grant_id", SqlType.Uuid],
                    redirect = row["redirect", SqlType.Text],
                    challenge = row["challenge", SqlType.Text],
                    nonce = row.getOrNull("nonce", SqlType.Text),
                )
                RedeemedCode(
                    code = code,
                    isFirst = row["is_first", SqlType.Bool],
                    isExpired = row["is_expired", SqlType.Bool],
                )
            }.bind()
        }
    }
}
