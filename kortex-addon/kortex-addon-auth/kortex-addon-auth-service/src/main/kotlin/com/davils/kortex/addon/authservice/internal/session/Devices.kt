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

package com.davils.kortex.addon.authservice.internal.session

import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.statement.StatementBuilder
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val DIGEST: String = "digest"
private const val AT: String = "at"
private const val EXPIRES: String = "expires"
private const val PLACE: String = "tenant = :tenant and account = :account"
private val lifetime: Duration = 365.days

internal class Devices(
    private val transaction: Transaction,
    private val tenant: Uuid,
    private val account: Uuid,
) {
    suspend fun recognize(digest: ByteString, at: Instant): Boolean {
        val recognized = placed(
            "update kortex_auth.devices set seen_at = :at, expires_at = :expires " +
                "where $PLACE and digest = :digest and expires_at > :at",
        ) {
            bytes(name = DIGEST, value = digest.toByteArray())
            instant(name = AT, value = at)
            instant(name = EXPIRES, value = at + lifetime)
        }
        return with(transaction) { execute(recognized).bind() == 1L }
    }

    suspend fun isAnyKnown(): Boolean {
        val known = placed("select from kortex_auth.devices where $PLACE limit 1") { }
        return with(transaction) { single(known) { }.bind() } != null
    }

    suspend fun remember(digest: ByteString, label: String?, at: Instant) {
        val remembered = placed(
            "insert into kortex_auth.devices (tenant, account, digest, label, created_at, seen_at, expires_at) " +
                "values (:tenant, :account, :digest, :label, :at, :at, :expires)",
        ) {
            bytes(name = DIGEST, value = digest.toByteArray())
            text(name = "label", value = label)
            instant(name = AT, value = at)
            instant(name = EXPIRES, value = at + lifetime)
        }
        with(transaction) { execute(remembered).bind() }
    }

    suspend fun forget(except: ByteString?) {
        val forgotten = placed(
            "delete from kortex_auth.devices where $PLACE and digest is distinct from :digest",
        ) { bytes(name = DIGEST, value = except?.toByteArray()) }
        with(transaction) { execute(forgotten).bind() }
    }

    private fun placed(sql: String, bind: StatementBuilder.() -> Unit): Statement = statement(sql) {
        uuid(name = "tenant", value = tenant)
        uuid(name = "account", value = account)
        bind()
    }
}
