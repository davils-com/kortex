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

package com.davils.kortex.addon.authservice.internal.tenant

import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.serialization.json.Json
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val SETTINGS: String = "settings"
private val format: Json = Json { ignoreUnknownKeys = true }

internal class Tenants(private val transaction: Transaction) {
    suspend fun add(tenant: NewTenant, at: Instant): Boolean {
        val added = statement(
            "insert into kortex_auth.tenants (id, slug, name, state, created_at) " +
                "values (:id, :slug, :name, 'active', :at) on conflict (slug) do nothing",
        ) {
            uuid(name = "id", value = tenant.id)
            text(name = "slug", value = tenant.slug)
            text(name = "name", value = tenant.name)
            instant(name = "at", value = at)
        }
        return with(transaction) { execute(added).bind() } == 1L
    }

    suspend fun page(after: Uuid?, limit: Int): List<Uuid> {
        val listed = statement(
            "select id from kortex_auth.tenants where id > :after order by id limit :limit",
        ) {
            uuid(name = "after", value = after ?: Uuid.NIL)
            int(name = "limit", value = limit)
        }
        return with(transaction) { query(listed) { row -> row["id", SqlType.Uuid] }.bind() }
    }

    suspend fun find(slug: String): Tenant? {
        val found = statement(
            "select id, slug, name, settings from kortex_auth.tenants where slug = :slug and state = 'active'",
        ) {
            text(name = "slug", value = slug)
        }
        return with(transaction) {
            single(found) { row ->
                Tenant(
                    id = row["id", SqlType.Uuid],
                    slug = row["slug", SqlType.Text],
                    name = row["name", SqlType.Text],
                    settings = format.decodeFromString(row[SETTINGS, SqlType.Jsonb]),
                )
            }.bind()
        }
    }

    suspend fun idOf(slug: String): Uuid? {
        val found = statement("select id from kortex_auth.tenants where slug = :slug") {
            text(name = "slug", value = slug)
        }
        return with(transaction) { single(found) { row -> row["id", SqlType.Uuid] }.bind() }
    }

    suspend fun changeState(tenant: Uuid, state: TenantState) {
        val changed = statement("update kortex_auth.tenants set state = :state where id = :id") {
            uuid(name = "id", value = tenant)
            text(name = "state", value = state.stored)
        }
        with(transaction) { execute(changed).bind() }
    }

    suspend fun settings(tenant: Uuid): StoredSettings {
        val found = statement("select revision, settings from kortex_auth.tenants where id = :id") {
            uuid(name = "id", value = tenant)
        }
        val stored = with(transaction) {
            single(found) { row ->
                val settings = format.decodeFromString<TenantSettings>(row[SETTINGS, SqlType.Jsonb])
                StoredSettings(revision = row["revision", SqlType.Int8], settings = settings)
            }.bind()
        }
        return checkNotNull(stored) { "The tenant is gone" }
    }

    suspend fun changeSettings(tenant: Uuid, next: StoredSettings) {
        val changed = statement(
            "update kortex_auth.tenants set settings = :settings, revision = :revision where id = :id",
        ) {
            uuid(name = "id", value = tenant)
            json(name = SETTINGS, value = format.encodeToString(TenantSettings.serializer(), next.settings))
            long(name = "revision", value = next.revision)
        }
        with(transaction) { execute(changed).bind() }
    }
}
