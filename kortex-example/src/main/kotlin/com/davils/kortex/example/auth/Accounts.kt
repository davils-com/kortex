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

package com.davils.kortex.example.auth

import com.davils.kortex.addon.authservice.Auth
import com.davils.kortex.addon.authservice.AuthSection
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kortex.addon.authservice.MessageSender
import com.davils.kortex.addon.job.Jobs
import com.davils.kortex.addon.job.JobsSection
import com.davils.kortex.addon.postgres.Postgres
import com.davils.kortex.addon.postgres.PostgresSection
import com.davils.kortex.core.configuration.install
import com.davils.kortex.example.AUTH
import com.davils.kortex.example.agent.AgentRole

internal fun authRole(): AgentRole = AgentRole(
    name = AUTH,
    sections = listOf(PostgresSection, JobsSection, AuthSection),
) { settings ->
    install(Postgres, settings[PostgresSection])
    install(Jobs, settings[JobsSection])
    install(Auth, settings[AuthSection]) { sender = MessageSender { MessageOutcome.Refused } }
}
