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

import com.davils.kortex.addon.authguard.api.model.AgentsAttribute
import com.davils.kortex.addon.authguard.api.model.AgentsAttributeKind
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authservice.internal.store.takeTurn
import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.serialization.json.Json
import kotlin.time.Instant

private const val COLUMNS: String = "name, title, description, resource, is_critical, attributes"
private val json: Json = Json { ignoreUnknownKeys = true }

internal class Catalog(private val transaction: Transaction) {
    suspend fun declare(owner: String, permissions: List<AgentsPermission>, at: Instant): Boolean {
        transaction.takeTurn("permissions")
        val isOwn = !isForeign(owner, permissions.map(AgentsPermission::name))
        if (isOwn) permissions.forEach { permission -> put(owner, permission, at) }
        return isOwn
    }

    private suspend fun isForeign(owner: String, names: List<String>): Boolean {
        val foreign = statement(
            "select from kortex_auth.permissions where name = any(:names) and owner <> :owner limit 1",
        ) {
            texts(name = "names", value = names)
            text(name = "owner", value = owner)
        }
        return with(transaction) { single(foreign) { }.bind() } != null
    }

    suspend fun list(): List<AgentsPermission> {
        val listed = statement("select $COLUMNS from kortex_auth.permissions order by name")
        return with(transaction) { query(listed, ::permissionOf).bind() }
    }

    private suspend fun put(owner: String, permission: AgentsPermission, at: Instant) {
        val put = statement(
            "insert into kortex_auth.permissions (name, owner, title, description, resource, is_critical, " +
                "attributes, updated_at) values (:name, :owner, :title, :description, :resource, :critical, " +
                ":attributes, :at) on conflict (name) do update set title = excluded.title, " +
                "description = excluded.description, resource = excluded.resource, " +
                "is_critical = excluded.is_critical, attributes = excluded.attributes, " +
                "updated_at = excluded.updated_at",
        ) {
            text(name = "name", value = permission.name)
            text(name = "owner", value = owner)
            text(name = "title", value = permission.title)
            text(name = "description", value = permission.description)
            text(name = "resource", value = permission.resource)
            boolean(name = "critical", value = permission.isCritical)
            json(name = "attributes", value = json.encodeToString(attributesOf(permission)))
            instant(name = "at", value = at)
        }
        with(transaction) { execute(put).bind() }
    }

    private fun attributesOf(permission: AgentsPermission): Map<String, String> =
        permission.attributes.orEmpty().associate { attribute -> attribute.name to attribute.kind.value }

    private fun permissionOf(row: Row): AgentsPermission {
        val attributes = json.decodeFromString<Map<String, String>>(row["attributes", SqlType.Jsonb])
        return AgentsPermission(
            name = row["name", SqlType.Text],
            title = row["title", SqlType.Text],
            description = row.getOrNull("description", SqlType.Text),
            resource = row.getOrNull("resource", SqlType.Text),
            isCritical = row["is_critical", SqlType.Bool],
            attributes = attributes.map { (name, kind) -> AgentsAttribute(name, AgentsAttributeKind(kind)) },
        )
    }
}
