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

import com.davils.kostgres.core.statement.Row
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Transaction
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

private const val TENANT: String = "tenant"
private const val VERSION: String = "version"
private const val SELECT: String =
    "select version, document, author, reason, created_at from kortex_auth.policies where tenant = :tenant"
private val json: Json = Json { ignoreUnknownKeys = true }

internal class Policies(private val transaction: Transaction, private val owner: Uuid) {
    suspend fun current(): PolicyVersion {
        val found = statement("$SELECT order by version desc limit 1") { uuid(name = TENANT, value = owner) }
        return with(transaction) { single(found, ::versionOf).bind() } ?: PolicyVersion.none
    }

    suspend fun find(version: Long): PolicyVersion? {
        val found = statement("$SELECT and version = :version") {
            uuid(name = TENANT, value = owner)
            long(name = VERSION, value = version)
        }
        return with(transaction) { single(found, ::versionOf).bind() }
    }

    suspend fun before(version: Long, limit: Int): List<PolicyVersion> {
        val listed = statement("$SELECT and version < :version order by version desc limit :limit") {
            uuid(name = TENANT, value = owner)
            long(name = VERSION, value = version)
            int(name = "limit", value = limit)
        }
        return with(transaction) { query(listed, ::versionOf).bind() }
    }

    suspend fun add(next: PolicyVersion) {
        val added = statement(
            "insert into kortex_auth.policies (tenant, version, document, author, reason, created_at) " +
                "values (:tenant, :version, :document, :author, :reason, :at)",
        ) {
            uuid(name = TENANT, value = owner)
            long(name = VERSION, value = next.version)
            json(name = "document", value = json.encodeToString(PolicyDocument.serializer(), next.document))
            text(name = "author", value = next.author)
            text(name = "reason", value = next.reason)
            instant(name = "at", value = next.at)
        }
        with(transaction) { execute(added).bind() }
    }

    private fun versionOf(row: Row): PolicyVersion = PolicyVersion(
        version = row["version", SqlType.Int8],
        document = json.decodeFromString(PolicyDocument.serializer(), row["document", SqlType.Jsonb]),
        author = row["author", SqlType.Text],
        reason = row["reason", SqlType.Text],
        at = row["created_at", SqlType.Timestamptz],
    )
}
