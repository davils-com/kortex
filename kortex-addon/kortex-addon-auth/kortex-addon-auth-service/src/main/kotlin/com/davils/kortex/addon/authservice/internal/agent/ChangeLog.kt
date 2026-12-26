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

package com.davils.kortex.addon.authservice.internal.agent

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Clock
import kotlin.time.Duration

internal class ChangeLog(
    private val database: TenantDatabase,
    private val clock: Clock,
    private val validity: Duration,
    private val most: Int = MOST,
) {
    suspend fun since(after: ULong?, page: String?): Outcome<ChangePage, DatabaseFailure> = database.across {
        val [low, high] = bounds()
        val begin = after ?: 0uL
        val isKnown = after != null && begin <= high
        val [position, id] = placeOf(page.orEmpty()) ?: Pair(begin.takeIf { isKnown } ?: 0uL, 0L)
        val found = changes(position = position, id = id, isWhole = !isKnown)
        val shown = found.take(most)
        ChangePage(
            position = low,
            next = shown.takeIf { found.size > most }?.run { nameOf(last()) },
            isWhole = !isKnown,
            changes = shown,
        )
    }

    private fun nameOf(change: Change): String = "${change.position}-${change.id}"

    private suspend fun Transaction.bounds(): Pair<ULong, ULong> {
        val read = statement(
            "select cast(pg_snapshot_xmin(s) as text) as low, cast(pg_snapshot_xmax(s) as text) as high " +
                "from pg_current_snapshot() s",
        )
        val bounds = single(read) { row -> row["low", SqlType.Text].toULong() to row["high", SqlType.Text].toULong() }
        return checkNotNull(bounds.bind()) { "The database has no snapshot" }
    }

    private suspend fun Transaction.changes(position: ULong, id: Long, isWhole: Boolean): List<Change> {
        val listed = statement(
            "select cast(c.position as text) as position, c.id, t.slug, c.kind, c.subject, c.at " +
                "from kortex_auth.changes c join kortex_auth.tenants t on t.id = c.tenant " +
                "where (c.position, c.id) > (cast(:position as xid8), :id) " +
                "and (not :whole or (c.kind = any(:ends) and c.at > :since)) order by c.position, c.id limit :most",
        ) {
            text(name = "position", value = "$position")
            long(name = "id", value = id)
            boolean(name = "whole", value = isWhole)
            texts(name = "ends", value = ends.toList())
            instant(name = "since", value = clock.now() - validity)
            int(name = "most", value = most + 1)
        }
        return query(listed, ::changeOf).bind()
    }

    private fun changeOf(row: Row): Change = Change(
        position = row["position", SqlType.Text].toULong(),
        id = row["id", SqlType.Int8],
        tenant = row["slug", SqlType.Text],
        kind = row["kind", SqlType.Text],
        subject = row["subject", SqlType.Text],
        at = row["at", SqlType.Timestamptz],
    )

    private fun placeOf(page: String): Pair<ULong, Long>? {
        val parts = page.split('-')
        val position = parts.first().toULongOrNull()
        val id = parts.getOrNull(1)?.toLongOrNull()
        if (position == null || id == null) return null
        return Pair(position, id)
    }

    companion object {
        const val MOST: Int = 1_000
        val ends: Set<String> = setOf("session", "grant", "account", "client", "tenant")
    }
}
