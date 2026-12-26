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

package com.davils.kortex.addon.authguard.internal.running

import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.authguard.api.client.AgentsPermissionClient
import com.davils.kortex.addon.authguard.api.model.AgentsAttribute
import com.davils.kortex.addon.authguard.api.model.AgentsAttributeKind
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authguard.api.model.AgentsPermissionList
import com.davils.kortex.addon.authguard.api.operation.AgentsDeclarePermissionsResult
import com.davils.kortex.addon.authguard.permission.PermissionCatalog
import com.davils.kortex.addon.authguard.permission.PermissionDescription

internal class Declaration(private val client: AgentsPermissionClient, catalog: PermissionCatalog) {
    private val sorted: List<PermissionDescription> = catalog.permissions.values.sortedBy(PermissionDescription::name)
    private val list: AgentsPermissionList = AgentsPermissionList(sorted.map(::told))

    @Volatile
    private var isDone: Boolean = catalog.permissions.isEmpty()

    fun repeat() {
        isDone = list.permissions.isEmpty()
    }

    suspend fun declare(): Boolean {
        if (isDone) return true
        val answer = attempted { client.declarePermissions(list) }.getOrNull()
        val isRefused = answer is AgentsDeclarePermissionsResult.Forbidden
        isDone = isRefused || answer is AgentsDeclarePermissionsResult.NoContent
        return !isRefused
    }

    private fun told(permission: PermissionDescription): AgentsPermission = AgentsPermission(
        name = permission.name,
        title = permission.title,
        description = permission.description,
        resource = permission.resource,
        isCritical = permission.isCritical,
        attributes = permission.attributes.map { (name, kind) ->
            AgentsAttribute(name = name, kind = AgentsAttributeKind(kind.reference))
        },
    )
}
