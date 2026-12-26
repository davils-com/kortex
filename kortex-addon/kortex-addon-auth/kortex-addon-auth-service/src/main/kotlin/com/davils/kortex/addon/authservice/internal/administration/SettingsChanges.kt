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

package com.davils.kortex.addon.authservice.internal.administration

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.permission.AdminDesk
import com.davils.kortex.addon.authservice.internal.permission.AdminPermissions
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PermissionRefusal
import com.davils.kortex.addon.authservice.internal.permission.PermissionTurn
import com.davils.kortex.addon.authservice.internal.tenant.StoredSettings
import com.davils.kortex.addon.authservice.internal.tenant.TenantSettings
import com.davils.kortex.addon.authservice.internal.tenant.Tenants

internal class SettingsChanges(private val desk: AdminDesk, private val tightening: Tightening) {
    suspend fun read(operator: Operator): Outcome<StoredSettings, PermissionRefusal> = desk.read(operator) { turn ->
        val refusal = turn.refusal(AdminPermissions.SETTINGS_READ)
        val stored = Tenants(turn.transaction).settings(turn.owner)
        refusal?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(stored)
    }

    suspend fun put(
        operator: Operator,
        base: Long,
        settings: TenantSettings,
    ): Outcome<StoredSettings, PermissionRefusal> = desk.changed(operator) { turn ->
        val stored = Tenants(turn.transaction).settings(turn.owner)
        val problems = tightening.problems(settings)
        val refusal = turn.refusal(AdminPermissions.SETTINGS_WRITE)
            ?: PermissionRefusal(PermissionProblem.Stale).takeIf { stored.revision != base }
            ?: PermissionRefusal(PermissionProblem.Invalid, problems).takeIf { problems.isNotEmpty() }
        val next = StoredSettings(revision = base + 1, settings = settings)
        refusal?.let { found -> Outcome.Failure(found) } ?: Outcome.Success(stored(turn, next))
    }

    private suspend fun stored(turn: PermissionTurn, next: StoredSettings): StoredSettings {
        Tenants(turn.transaction).changeSettings(turn.owner, next)
        turn.record(action = "tenant.settings", outcome = "changed", details = mapOf("revision" to "${next.revision}"))
        return next
    }
}
