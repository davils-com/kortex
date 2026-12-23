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

package com.davils.kortex.example.operator

import com.davils.kapi.runtime.client.ApiClient
import com.davils.katalog.files.Disk
import com.davils.kortex.controlplane.authority.AuthoritySection
import com.davils.kortex.controlplane.authority.ownCredentials
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.launch.launch
import com.davils.kortex.example.CONTROL_PLANE
import com.davils.kortex.example.OPERATOR
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.controlplane.SigningKey
import com.davils.kortex.example.release
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ClientsSection
import com.davils.kortex.network.client.ServiceClients

internal class Mesh(
    private val clients: ServiceClients,
    val disk: Disk,
    val plan: OperatorModel,
    val notes: Notes,
) {
    val controlPlane: ApiClient get() = clients.api(CONTROL_PLANE)

    fun api(service: String): ApiClient = clients.api(service)

    override fun toString(): String = "Mesh($clients)"
}

internal suspend fun onMesh(
    options: List<String>,
    service: String = OPERATOR,
    work: suspend (Mesh) -> Unit,
): RoleExit {
    val notes = Notes()
    val exit = launch(options) {
        name = service
        version = release
        sections(AuthoritySection, ClientsSection, OperatorSection)
        kortex { settings ->
            val key = SigningKey.of(settings)
            val credentials = ownCredentials(service) {
                settings[AuthoritySection].applyTo(this)
                signer = key
            }
            val plan = planOf(settings)
            kaddon {
                install(Clients, settings[ClientsSection]) { tls = credentials.client }
                install(
                    errand(notes, needs = { requires(Clients) }) { clients ->
                        work(Mesh(clients = clients, disk = Disk(dispatcher), plan = plan, notes = notes))
                    },
                )
            }
        }
    }
    return notes.exit(exit)
}
