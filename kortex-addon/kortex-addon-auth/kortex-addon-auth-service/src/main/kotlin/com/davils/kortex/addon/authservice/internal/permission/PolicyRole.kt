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

import com.davils.kortex.addon.authguard.api.model.AgentsRole
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import kotlinx.serialization.Serializable

@Serializable
internal data class PolicyRole(
    val name: String,
    val title: String,
    val description: String? = null,
    val includes: List<String> = emptyList(),
    val allow: List<AgentsRule> = emptyList(),
    val deny: List<AgentsRule> = emptyList(),
    val isApprovalRequired: Boolean = false,
    val emergencyMinutes: Int? = null,
) {
    fun told(): AgentsRole = AgentsRole(name = name, includes = includes, allow = allow, deny = deny)
}
