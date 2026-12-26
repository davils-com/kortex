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

package com.davils.kortex.addon.authservice.internal.client

import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.json.Json
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val CLIENT: String = "client"
private const val DIGEST: String = "digest"
private const val EXPIRES: String = "expires"
private const val AT: String = "at"
private const val ACTIVE: String = "tenant = :tenant and id = :client and state = 'active'"
private val json: Json = Json { ignoreUnknownKeys = true }

internal class Clients(private val transaction: Transaction, private val tenant: Uuid) {
    suspend fun put(client: OAuthClient, at: Instant) {
        val put = statement(
            "insert into kortex_auth.clients (tenant, id, name, state, settings, created_at, updated_at) " +
                "values (:tenant, :client, :name, 'active', :settings, :at, :at) on conflict (tenant, id) " +
                "do update set name = excluded.name, settings = excluded.settings, updated_at = excluded.updated_at",
        ) {
            uuid(name = TENANT, value = tenant)
            text(name = CLIENT, value = client.id)
            text(name = "name", value = client.name)
            json(name = "settings", value = json.encodeToString(OAuthClient.serializer(), client))
            instant(name = AT, value = at)
        }
        with(transaction) { execute(put).bind() }
    }

    suspend fun find(id: String): OAuthClient? {
        val found = statement("select settings from kortex_auth.clients where $ACTIVE") {
            uuid(name = TENANT, value = tenant)
            text(name = CLIENT, value = id)
        }
        return with(transaction) {
            single(found) { row ->
                json.decodeFromString(OAuthClient.serializer(), row["settings", SqlType.Jsonb])
            }.bind()
        }
    }

    suspend fun addSecret(client: String, digest: ByteString, at: Instant, retiresAt: Instant) {
        val retired = statement(
            "update kortex_auth.client_secrets set expires_at = least(expires_at, :expires) " +
                "where tenant = :tenant and client = :client",
        ) {
            uuid(name = TENANT, value = tenant)
            text(name = CLIENT, value = client)
            instant(name = EXPIRES, value = retiresAt)
        }
        val added = statement(
            "insert into kortex_auth.client_secrets (tenant, client, digest, created_at) " +
                "values (:tenant, :client, :digest, :at)",
        ) {
            uuid(name = TENANT, value = tenant)
            text(name = CLIENT, value = client)
            bytes(name = DIGEST, value = digest.toByteArray())
            instant(name = AT, value = at)
        }
        with(transaction) {
            execute(retired).bind()
            execute(added).bind()
        }
    }

    suspend fun holds(client: String, digest: ByteString, at: Instant): Boolean {
        val held = statement(
            "select from kortex_auth.client_secrets where tenant = :tenant and client = :client " +
                "and digest = :digest and (expires_at is null or expires_at > :at)",
        ) {
            uuid(name = TENANT, value = tenant)
            text(name = CLIENT, value = client)
            bytes(name = DIGEST, value = digest.toByteArray())
            instant(name = AT, value = at)
        }
        return with(transaction) { single(held) { }.bind() } != null
    }

    suspend fun claim(client: String, assertion: ByteString, expiresAt: Instant): Boolean {
        val claimed = statement(
            "insert into kortex_auth.client_assertions (tenant, client, digest, expires_at) " +
                "values (:tenant, :client, :digest, :expires) on conflict do nothing",
        ) {
            uuid(name = TENANT, value = tenant)
            text(name = CLIENT, value = client)
            bytes(name = DIGEST, value = assertion.toByteArray())
            instant(name = EXPIRES, value = expiresAt)
        }
        return with(transaction) { execute(claimed).bind() == 1L }
    }
}
