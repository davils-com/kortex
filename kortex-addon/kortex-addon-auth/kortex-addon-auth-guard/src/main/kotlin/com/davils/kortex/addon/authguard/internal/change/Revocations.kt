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
import com.davils.kortex.addon.authguard.internal.token.CheckedToken
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Instant

internal class Revocations {
    @Volatile
    private var ended: ConcurrentHashMap<String, Ended> = ConcurrentHashMap()

    val size: Int get() = ended.size

    fun replace(changes: List<AgentsChange>) {
        val fresh = ConcurrentHashMap<String, Ended>()
        changes.forEach { change -> fresh.keep(change) }
        ended = fresh
    }

    fun add(changes: List<AgentsChange>, at: Instant) {
        val current = ended
        current.values.removeIf { found -> found.until < at }
        changes.forEach { change -> current.keep(change) }
    }

    fun isEnded(token: CheckedToken): Boolean {
        val current = ended
        val ways = listOfNotNull(
            token.session?.let { session -> ChangeKinds.SESSION to session },
            token.grant?.let { grant -> ChangeKinds.GRANT to grant },
        )
        val owners = token.clients.map { client -> ChangeKinds.CLIENT to client } +
            listOf(ChangeKinds.ACCOUNT to token.subject, ChangeKinds.TENANT to token.tenant)
        val isOver = ways.any { (kind, subject) -> current.containsKey(keyOf(token.tenant, kind, subject)) }
        val ends = owners.mapNotNull { (kind, subject) -> current[keyOf(token.tenant, kind, subject)] }
        return isOver || ends.any { found -> found.at.epochSeconds >= token.issuedAt.epochSeconds }
    }

    private fun ConcurrentHashMap<String, Ended>.keep(change: AgentsChange) {
        val until = change.until ?: return
        val key = keyOf(tenant = change.tenant, kind = change.kind, subject = change.subject)
        merge(key, Ended(change.at, until)) { former, next -> maxOf(a = former, b = next, compareBy(Ended::at)) }
    }

    private fun keyOf(tenant: String, kind: String, subject: String): String = "$tenant $kind $subject"
}
