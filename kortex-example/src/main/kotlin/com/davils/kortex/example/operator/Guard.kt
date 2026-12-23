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

import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.etcd.EtcdSection
import com.davils.kortex.core.configuration.install
import com.davils.kortex.core.launch.launch
import com.davils.kortex.example.CONTROL_PLANE
import com.davils.kortex.example.OPERATOR
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.release
import com.davils.kvant.core.auth.Auth
import com.davils.kvant.core.auth.PermissionType
import kotlinx.io.bytestring.encodeToByteString

private const val PREFIX: String = "/kortex/"

internal suspend fun guard(options: List<String>): RoleExit {
    val notes = Notes()
    val exit = launch(options) {
        name = OPERATOR
        version = release
        sections(EtcdSection)
        kortex { settings ->
            kaddon {
                install(Etcd, settings[EtcdSection])
                install(errand(notes, needs = { requires(Etcd) }) { client -> guarded(client.auth, notes) })
            }
        }
    }
    return notes.exit(exit)
}

private suspend fun guarded(auth: Auth, notes: Notes) {
    if (auth.status().isEnabled) return notes.note("etcd is guarded already")
    val roles = auth.roles.list()
    val users = auth.users.list()
    listOf(ETCD_ROOT, CONTROL_PLANE).forEach { name ->
        if (name !in roles) auth.roles.add(name)
        if (name !in users) auth.users.add(name = name, password = null)
        auth.users.grantRole(user = name, role = name)
    }
    auth.roles.grantPermission(CONTROL_PLANE, PermissionType.READWRITE, PREFIX.encodeToByteString()) { prefix() }
    auth.enable()
    notes.note("etcd lets the control plane read and write below $PREFIX and nobody else")
}
