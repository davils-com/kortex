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

package com.davils.kortex.example.controlplane

import com.davils.kortex.controlplane.ControlPlane
import com.davils.kortex.controlplane.ControlPlaneSection
import com.davils.kortex.controlplane.authority.Authority
import com.davils.kortex.controlplane.authority.AuthoritySection
import com.davils.kortex.controlplane.authority.ownCredentials
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.etcd.EtcdSection
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.launch.launch
import com.davils.kortex.core.logging.LoggingSection
import com.davils.kortex.example.CONTROL_PLANE
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.release
import com.davils.kortex.example.standards
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.ServerSection

internal suspend fun controlPlane(arguments: List<String>): RoleExit {
    val exit = launch(arguments) {
        name = CONTROL_PLANE
        version = release
        sections(LoggingSection, ServerSection, EtcdSection, AuthoritySection, ControlPlaneSection)
        kortex { settings ->
            val key = SigningKey.of(settings)
            val credentials = ownCredentials(CONTROL_PLANE) {
                settings[AuthoritySection].applyTo(this)
                signer = key
            }
            kaddon {
                standards(settings)
                install(Server, settings[ServerSection]) {
                    meshTls = credentials.mesh
                    bootstrapTls = credentials.bootstrap
                }
                install(Etcd, settings[EtcdSection])
                install(Authority, settings[AuthoritySection]) {
                    signer = key
                    own = credentials
                }
                install(ControlPlane, settings[ControlPlaneSection])
            }
        }
    }
    return RoleExit(exit)
}
