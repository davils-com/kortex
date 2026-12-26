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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kortex.addon.authguard.api.model.AgentsPermission

internal object AdminPermissions {
    const val OWNER: String = "auth"
    const val ACCOUNTS_READ: String = "auth.accounts.read"
    const val ACCOUNTS_WRITE: String = "auth.accounts.write"
    const val GROUPS_READ: String = "auth.groups.read"
    const val GROUPS_WRITE: String = "auth.groups.write"
    const val POLICY_READ: String = "auth.policy.read"
    const val POLICY_WRITE: String = "auth.policy.write"
    const val ASSIGNMENTS_READ: String = "auth.assignments.read"
    const val ASSIGNMENTS_WRITE: String = "auth.assignments.write"
    const val AUDIT_READ: String = "auth.audit.read"
    const val SETTINGS_READ: String = "auth.settings.read"
    const val SETTINGS_WRITE: String = "auth.settings.write"

    private val titles: Map<String, String> = mapOf(
        ACCOUNTS_READ to "See the users",
        ACCOUNTS_WRITE to "Change, block and delete users",
        GROUPS_READ to "See the groups and the units",
        GROUPS_WRITE to "Change the groups and the units",
        POLICY_READ to "See the roles",
        POLICY_WRITE to "Change the roles",
        ASSIGNMENTS_READ to "See who has which role",
        ASSIGNMENTS_WRITE to "Give and take roles",
        AUDIT_READ to "Read the audit trail",
        SETTINGS_READ to "See the settings of the tenant",
        SETTINGS_WRITE to "Change the settings of the tenant",
    )

    val reading: List<String> = titles.keys.filter { name -> name.endsWith(".read") }

    val catalog: List<AgentsPermission> = titles.map { (name, title) ->
        AgentsPermission(name = name, title = title, isCritical = true)
    }
}
