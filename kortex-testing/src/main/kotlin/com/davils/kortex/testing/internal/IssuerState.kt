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

package com.davils.kortex.testing.internal

import com.davils.kortex.addon.authguard.api.model.AgentsChange
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRole
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.testing.TestIssuer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

internal class IssuerState {
    private val told: MutableList<AgentsChange> = CopyOnWriteArrayList()
    private val roles: MutableMap<String, AgentsRole> = ConcurrentHashMap()
    private val grants: MutableMap<String, List<AgentsRoleGrant>> = ConcurrentHashMap()
    private val sessions: MutableMap<String, Int> = ConcurrentHashMap()

    @Volatile
    var isUnavailable: Boolean = false

    val changes: List<AgentsChange> get() = told.toList()

    val policy: AgentsPolicy
        get() = AgentsPolicy(version = told.size.toLong(), roles = roles.values.toList(), units = emptyList())

    fun describe(role: AgentsRole) {
        roles[role.name] = role
        tell(kind = "policy", subject = role.name)
    }

    fun give(user: String, grant: AgentsRoleGrant) {
        val _ = grants.merge(user, listOf(grant)) { former, added -> former.filter { it.role != grant.role } + added }
        tell(kind = RIGHTS, subject = "$USER:$user")
    }

    fun take(user: String, role: String) {
        val _ = grants.computeIfPresent(user) { _, former -> former.filter { grant -> grant.role != role } }
        tell(kind = RIGHTS, subject = "$USER:$user")
    }

    fun signOut(user: String) {
        val ended = sessionOf(user)
        val _ = sessions.merge(user, 1, Int::plus)
        tell(kind = "session", subject = ended, kept = memory)
    }

    fun sessionOf(user: String): String = "$user-${sessions[user] ?: 0}"

    fun grantsOf(user: String): List<AgentsRoleGrant> = grants[user].orEmpty()

    private fun tell(kind: String, subject: String, kept: Duration? = null) {
        val now = Clock.System.now()
        val until = kept?.let { time -> now + time }
        told += AgentsChange(tenant = TestIssuer.TENANT, kind = kind, subject = subject, at = now, until = until)
    }

    companion object {
        const val USER: String = "user"
        private const val RIGHTS: String = "rights"
        private val memory: Duration = 1.hours
    }
}
