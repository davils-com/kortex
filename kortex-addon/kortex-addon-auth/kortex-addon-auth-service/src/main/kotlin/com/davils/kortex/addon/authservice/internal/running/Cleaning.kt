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

package com.davils.kortex.addon.authservice.internal.running

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.audit.AuditTrail
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kortex.addon.authservice.internal.tenant.TenantWalk
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val BATCH: Int = 1_000
private const val EXPIRED: String = "expires_at < :at"
private const val OVER: String = "($EXPIRED or idles_at < :at or ended_at < :at)"

internal class Cleaning(
    private val database: TenantDatabase,
    private val clock: Clock,
    private val auditTime: Duration,
) {
    suspend fun clean(): Boolean = TenantWalk(database).each { tenant -> clean(tenant) is Outcome.Success }

    private suspend fun clean(tenant: Uuid): Outcome<Unit, DatabaseFailure> {
        val at = clock.now()
        val failures = rules.mapNotNull { rule ->
            var deleted = deleted(tenant = tenant, rule = rule, at = at)
            while (deleted.getOrNull() == BATCH.toLong()) deleted = deleted(tenant = tenant, rule = rule, at = at)
            deleted.failureOrNull()
        }
        val trimmed = trimmed(tenant, at - auditTime)
        val all = failures + listOfNotNull(trimmed)
        return all.firstOrNull()?.let { failure -> Outcome.Failure(failure) } ?: Outcome.Success(Unit)
    }

    private suspend fun trimmed(tenant: Uuid, before: Instant): DatabaseFailure? {
        val trim: suspend () -> Outcome<Long, DatabaseFailure> = {
            database.write(tenant) { AuditTrail(this, tenant).trim(before) }
        }
        var trimmed = trim()
        while (trimmed.getOrNull() == BATCH.toLong()) trimmed = trim()
        return trimmed.failureOrNull()
    }

    private suspend fun deleted(tenant: Uuid, rule: Rule, at: Instant): Outcome<Long, DatabaseFailure> =
        database.write(tenant) { delete(tenant = tenant, rule = rule, at = at) }

    private suspend fun Transaction.delete(tenant: Uuid, rule: Rule, at: Instant): Long {
        val deleted = statement(
            "delete from kortex_auth.${rule.table} where ctid = any(array(" +
                "select ctid from kortex_auth.${rule.table} where tenant = :tenant and ${rule.condition} " +
                "limit $BATCH for update skip locked))",
        ) {
            uuid(name = "tenant", value = tenant)
            instant(name = "at", value = at - rule.age)
        }
        return execute(deleted).bind()
    }

    private class Rule(val table: String, val condition: String, hours: Int = 0) {
        val age = hours.hours
    }

    private companion object {
        private const val DAY: Int = 24
        private const val LONGEST_OUTAGE: Int = 3
        private val rules: List<Rule> = listOf(
            Rule(table = "attempts", condition = EXPIRED),
            Rule(table = "tickets", condition = EXPIRED),
            Rule(table = "devices", condition = EXPIRED),
            Rule(table = "sessions", condition = OVER, hours = DAY),
            Rule(table = "client_assertions", condition = EXPIRED),
            Rule(table = "client_secrets", condition = EXPIRED),
            Rule(table = "authorizations", condition = EXPIRED),
            Rule(table = "codes", condition = EXPIRED, hours = DAY),
            Rule(table = "grants", condition = OVER, hours = DAY),
            Rule(table = "changes", condition = "at < :at", hours = LONGEST_OUTAGE),
            Rule(table = "throttles", condition = "updated_at < :at", hours = DAY),
            Rule(
                table = "accounts",
                condition = "state = 'unverified' and created_at < :at and not exists (select 1 from " +
                    "kortex_auth.tickets t where t.tenant = accounts.tenant and t.account = accounts.id)",
                hours = DAY,
            ),
        )
    }
}
