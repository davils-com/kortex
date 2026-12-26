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

package com.davils.kortex.addon.postgres.internal

import com.davils.kortex.core.coordination.Fence
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.statement.StatementBuilder
import com.davils.kostgres.core.statement.statement
import kotlin.time.Duration
import kotlin.time.DurationUnit

private const val TABLE: String = "table"
private const val SERVICE: String = "service"
private const val LEASE: String = "lease"
private const val HOLDER: String = "holder"
private const val FENCE: String = "fence"
private const val KEY: String = "key"
private const val VALUE: String = "value"
private const val COUNT: String = "count"
private const val MOST: String = "most"
private const val DURATION: String = "duration"
private const val PLACE: String = "service = :service and lease = :lease"
private const val EXPIRY: String = "clock_timestamp() + make_interval(secs => :duration)"
private const val PRUNED: Int = 100

internal class CoordinationStatements(private val tables: CoordinationTables, private val service: String) {
    fun renew(lease: String, holder: String, ttl: Duration): Statement = on(
        tables.leases,
        "update :table set expires_at = $EXPIRY where $PLACE and holder = :holder " +
            "and expires_at > clock_timestamp() returning fence",
    ) {
        text(name = LEASE, value = lease)
        text(name = HOLDER, value = holder)
        duration(ttl)
    }

    fun take(lease: String, holder: String, ttl: Duration): Statement = on(
        tables.leases,
        "insert into :table as held (service, lease, holder, fence, expires_at) " +
            "values (:service, :lease, :holder, nextval(:fences::regclass), $EXPIRY) " +
            "on conflict (service, lease) do update set holder = excluded.holder, fence = excluded.fence, " +
            "expires_at = excluded.expires_at where held.expires_at <= clock_timestamp() returning fence",
    ) {
        text(name = LEASE, value = lease)
        text(name = HOLDER, value = holder)
        text(name = "fences", value = tables.fences)
        duration(ttl)
    }

    fun release(lease: String, fence: Fence): Statement =
        on(tables.leases, "delete from :table where $PLACE and fence = :fence") {
            text(name = LEASE, value = lease)
            long(name = FENCE, value = fence.token)
        }

    fun hold(lease: String, fence: Fence): Statement = on(
        tables.leases,
        "select fence from :table where $PLACE and fence = :fence and expires_at > clock_timestamp() for share",
    ) {
        text(name = LEASE, value = lease)
        long(name = FENCE, value = fence.token)
    }

    fun forgetClaims(): Statement = on(
        tables.claims,
        "delete from :table where ctid = any (array (select ctid from :table where service = :service " +
            "and expires_at <= clock_timestamp() order by expires_at limit $PRUNED for update skip locked))",
    ) { }

    fun countClaims(most: Int): Statement = counted(tables.claims, most)

    fun findClaim(lease: String, key: String): Statement =
        on(tables.claims, "select key from :table where $PLACE and key = :key") {
            text(name = LEASE, value = lease)
            text(name = KEY, value = key)
        }

    fun claim(lease: String, fence: Fence, key: String, retention: Duration): Statement = on(
        tables.claims,
        "insert into :table as known (service, lease, key, fence, expires_at) " +
            "values (:service, :lease, :key, :fence, $EXPIRY) " +
            "on conflict (service, lease, key) do update set fence = excluded.fence, " +
            "expires_at = excluded.expires_at where known.expires_at <= clock_timestamp()",
    ) {
        text(name = LEASE, value = lease)
        text(name = KEY, value = key)
        long(name = FENCE, value = fence.token)
        duration(retention)
    }

    fun countRecords(most: Int): Statement = counted(tables.records, most)

    fun load(lease: String, key: String): Statement =
        on(tables.records, "select value from :table where $PLACE and key = :key") {
            text(name = LEASE, value = lease)
            text(name = KEY, value = key)
        }

    fun save(lease: String, fence: Fence, key: String, value: String): Statement = on(
        tables.records,
        "insert into :table (service, lease, key, fence, value) values (:service, :lease, :key, :fence, :value) " +
            "on conflict (service, lease, key) do update set fence = excluded.fence, value = excluded.value",
    ) {
        text(name = LEASE, value = lease)
        text(name = KEY, value = key)
        long(name = FENCE, value = fence.token)
        text(name = VALUE, value = value)
    }

    fun remove(lease: String, key: String): Statement =
        on(tables.records, "delete from :table where $PLACE and key = :key") {
            text(name = LEASE, value = lease)
            text(name = KEY, value = key)
        }

    private fun counted(table: QualifiedName, most: Int): Statement = on(
        table,
        "select count(*) as count from (select from :table where service = :service limit :most) as found",
    ) { int(name = MOST, value = most) }

    private fun on(table: QualifiedName, sql: String, bind: StatementBuilder.() -> Unit): Statement = statement(sql) {
        identifier(TABLE, table)
        text(name = SERVICE, value = service)
        bind()
    }

    private fun StatementBuilder.duration(duration: Duration) {
        double(name = DURATION, value = duration.toDouble(DurationUnit.SECONDS))
    }

    companion object {
        val durable: Statement = statement("select set_config('synchronous_commit', 'on', true)")

        fun fenceOf(row: Row): Fence = Fence(row[FENCE, SqlType.Int8])

        fun countOf(row: Row): Long = row[COUNT, SqlType.Int8]

        fun valueOf(row: Row): String = row[VALUE, SqlType.Text]
    }
}
