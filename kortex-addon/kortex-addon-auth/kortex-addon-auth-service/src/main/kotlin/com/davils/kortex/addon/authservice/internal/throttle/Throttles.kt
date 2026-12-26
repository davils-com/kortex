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

package com.davils.kortex.addon.authservice.internal.throttle

import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.statement.StatementBuilder
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlin.time.DurationUnit
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val PLACE: String = "tenant = :tenant and scope = :scope and subject = :subject"
private const val DRAINED: String = "extract(epoch from cast(:at as timestamptz) - t.updated_at) / :drain"
private const val COUNT: String = "(greatest(t.failures - $DRAINED, 0) + 1)"
private const val GROWTH: String = "power(2, least(greatest($COUNT - :free, 0), 30))"

internal class Throttles(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun charge(scope: ThrottleScope, subject: ByteString, rule: ThrottleRule, at: Instant): Instant? {
        val charged = placed(
            "insert into kortex_auth.throttles as t (tenant, scope, subject, failures, updated_at) " +
                "values (:tenant, :scope, :subject, 1, :at) on conflict (tenant, scope, subject) do update " +
                "set failures = $COUNT, updated_at = :at, blocked_until = case when $COUNT < :free then null " +
                "else cast(:at as timestamptz) + make_interval(secs => least(:longest, :pause * $GROWTH)) end " +
                "where t.blocked_until is null or t.blocked_until <= :at returning failures",
            scope,
            subject,
        ) {
            instant(name = "at", value = at)
            double(name = "drain", value = rule.drain.toDouble(DurationUnit.SECONDS))
            int(name = "free", value = rule.free)
            double(name = "pause", value = rule.pause.toDouble(DurationUnit.SECONDS))
            double(name = "longest", value = rule.longest.toDouble(DurationUnit.SECONDS))
        }
        val failures = with(transaction) { single(charged) { row -> row["failures", SqlType.Float8] }.bind() }
        if (failures != null) return null
        return blockedUntil(scope, subject) ?: at
    }

    suspend fun forgive(scope: ThrottleScope, subject: ByteString) {
        val forgiven = placed("delete from kortex_auth.throttles where $PLACE", scope, subject) { }
        with(transaction) { execute(forgiven).bind() }
    }

    suspend fun refund(scope: ThrottleScope, subject: ByteString) {
        val refunded = placed(
            "update kortex_auth.throttles set failures = greatest(failures - 1, 0), blocked_until = null where $PLACE",
            scope,
            subject,
        ) { }
        with(transaction) { execute(refunded).bind() }
    }

    private suspend fun blockedUntil(scope: ThrottleScope, subject: ByteString): Instant? {
        val blocked = placed(
            "select blocked_until from kortex_auth.throttles where $PLACE and blocked_until is not null",
            scope,
            subject,
        ) { }
        return with(transaction) { single(blocked) { row -> row["blocked_until", SqlType.Timestamptz] }.bind() }
    }

    private fun placed(
        sql: String,
        scope: ThrottleScope,
        subject: ByteString,
        bind: StatementBuilder.() -> Unit,
    ): Statement = statement(sql) {
        uuid(name = "tenant", value = tenant)
        text(name = "scope", value = scope.stored)
        bytes(name = "subject", value = subject.toByteArray())
        bind()
    }
}
