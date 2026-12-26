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

import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val ID: String = "id"

internal class Units(private val transaction: Transaction, private val owner: Uuid) {
    suspend fun list(): List<OrganizationUnit> {
        val listed = statement("select id, parent, name from kortex_auth.units where tenant = :tenant order by id") {
            uuid(name = TENANT, value = owner)
        }
        return with(transaction) {
            query(listed) { row ->
                OrganizationUnit(
                    id = row[ID, SqlType.Text],
                    parent = row.getOrNull("parent", SqlType.Text),
                    name = row["name", SqlType.Text],
                )
            }.bind()
        }
    }

    suspend fun put(unit: OrganizationUnit, at: Instant) {
        val put = statement(
            "insert into kortex_auth.units (tenant, id, parent, name, created_at, updated_at) " +
                "values (:tenant, :id, :parent, :name, :at, :at) on conflict (tenant, id) do update " +
                "set parent = excluded.parent, name = excluded.name, updated_at = excluded.updated_at",
        ) {
            uuid(name = TENANT, value = owner)
            text(name = ID, value = unit.id)
            text(name = "parent", value = unit.parent)
            text(name = "name", value = unit.name)
            instant(name = "at", value = at)
        }
        with(transaction) { execute(put).bind() }
    }

    suspend fun isUsed(id: String): Boolean {
        val used = statement(
            "select from kortex_auth.units u where u.tenant = :tenant and u.id = :id and " +
                "(exists (select from kortex_auth.units c where c.tenant = u.tenant and c.parent = u.id) or " +
                "exists (select from kortex_auth.assignments a where a.tenant = u.tenant and a.unit = u.id))",
        ) {
            uuid(name = TENANT, value = owner)
            text(name = ID, value = id)
        }
        return with(transaction) { single(used) { }.bind() } != null
    }

    suspend fun remove(id: String): Boolean {
        val removed = statement("delete from kortex_auth.units where tenant = :tenant and id = :id") {
            uuid(name = TENANT, value = owner)
            text(name = ID, value = id)
        }
        return with(transaction) { execute(removed).bind() } == 1L
    }
}
