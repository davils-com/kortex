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

package com.davils.kortex.example.agent

import com.davils.kortex.agent.Agent
import com.davils.kortex.agent.AgentSection
import com.davils.kortex.agent.MeshDiscovery
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.launch.launch
import com.davils.kortex.core.logging.LoggingSection
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.release
import com.davils.kortex.example.standards
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ClientsSection
import com.davils.kortex.network.enrollment.EnrollmentSection
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.ServerSection

internal suspend fun agent(role: AgentRole, arguments: List<String>): RoleExit {
    val exit = launch(arguments) {
        name = role.name
        version = release
        sections(LoggingSection, EnrollmentSection, ServerSection, ClientsSection, AgentSection)
        role.sections.forEach { section -> sections(section) }
        kortex { settings ->
            val enrolled = credentials(settings)
            val found = MeshDiscovery()
            kaddon {
                standards(settings)
                install(Server, settings[ServerSection]) { meshTls = enrolled.server }
                install(Clients, settings[ClientsSection]) {
                    tls = enrolled.client
                    discovery = found
                }
                install(Agent, settings[AgentSection]) {
                    credentials = enrolled
                    discovery = found
                }
                role.topic(this, settings)
            }
        }
    }
    return RoleExit(exit)
}
