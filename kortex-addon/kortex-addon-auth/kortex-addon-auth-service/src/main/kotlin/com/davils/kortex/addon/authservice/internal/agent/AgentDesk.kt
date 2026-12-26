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

import com.davils.kortex.addon.authservice.AuthAgent
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.permission.PolicyDesk
import com.davils.kortex.addon.authservice.internal.web.Desks
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private val skew: Duration = 2.minutes

internal class AgentDesk(
    val desks: Desks,
    val rules: TokenRules,
    val changes: ChangeLog,
    val policies: PolicyDesk,
    agents: List<AuthAgent>,
) {
    private val actors: Map<String, Actor> = agents.associate { agent ->
        agent.peer to Actor(id = agent.peer, audience = agent.audience, targets = agent.targets)
    }

    fun actorOf(peer: String?): Actor? = actors[peer]

    companion object {
        fun validityOf(rules: TokenRules): Duration = rules.access + skew
    }
}
