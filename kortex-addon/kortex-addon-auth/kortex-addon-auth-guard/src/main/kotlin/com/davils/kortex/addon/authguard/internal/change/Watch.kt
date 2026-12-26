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

package com.davils.kortex.addon.authguard.internal.change

import com.davils.kortex.addon.authguard.api.model.AgentsChange
import com.davils.kortex.addon.authguard.api.model.AgentsChangeList
import com.davils.kortex.addon.authguard.internal.permission.RightsBook
import com.davils.kortex.addon.authguard.internal.token.CheckedToken
import kotlin.time.Clock
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class Watch(
    private val pages: suspend (String?) -> List<AgentsChangeList>?,
    private val clock: Clock,
    private val timeSource: TimeSource.WithComparableMarks,
    private val outage: Duration,
    private val freshness: Freshness,
    private val renewed: suspend (Set<String>) -> Unit,
) {
    private val revocations: Revocations = Revocations()

    @Volatile
    private var last: Reading? = null

    val address: String? get() = last?.takeIf(::isRecent)?.address

    fun isWithin(age: Duration): Boolean = last?.let { reading -> reading.at.elapsedNow() <= age } ?: false

    suspend fun renew(): Boolean {
        val at = timeSource.markNow()
        val known = last?.takeIf(::isRecent)
        val read = pages(known?.position) ?: return false
        take(read)
        val first = read.first()
        last = Reading(position = first.position, address = first.address, at = at)
        return true
    }

    fun isEnded(token: CheckedToken): Boolean = revocations.isEnded(token)

    private suspend fun take(read: List<AgentsChangeList>) {
        val changes = read.flatMap(AgentsChangeList::changes)
        val isWhole = read.first().isWhole
        if (isWhole) revocations.replace(changes)
        if (isWhole) freshness.forget()
        freshness.change(changes.mapNotNull(::keyOf))
        if (!isWhole) revocations.add(changes, clock.now())
        val rekeyed = changes.filter { change -> change.kind == ChangeKinds.KEYS }
        if (rekeyed.isNotEmpty()) renewed(rekeyed.mapTo(mutableSetOf(), AgentsChange::tenant))
    }

    private fun keyOf(change: AgentsChange): String? {
        val policy = RightsBook.policyKey(change.tenant)
        val rights = RightsBook.rightsKey(tenant = change.tenant, subject = change.subject)
        val keys = mapOf(ChangeKinds.POLICY to policy, ChangeKinds.RIGHTS to rights)
        return keys[change.kind]
    }

    private fun isRecent(reading: Reading): Boolean = reading.at.elapsedNow() <= outage

    private class Reading(val position: String, val address: String, val at: ComparableTimeMark)
}
