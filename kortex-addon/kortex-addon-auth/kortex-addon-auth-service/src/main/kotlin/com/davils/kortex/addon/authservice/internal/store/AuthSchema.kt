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

package com.davils.kortex.addon.authservice.internal.store

import com.davils.kortex.addon.postgres.SchemaPart
import com.davils.kortex.addon.postgres.TableRight
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.migration.classpath

private val appended: Set<TableRight> = setOf(TableRight.Select, TableRight.Insert)
private val kept: Set<TableRight> = setOf(TableRight.Select, TableRight.Insert, TableRight.Update)
private val changed: Set<TableRight> = TableRight.entries.toSet()

internal object AuthSchema {
    private val scripts: List<String> =
        listOf("V1__accounts.sql", "V2__tokens.sql", "V3__changes.sql", "V4__permissions.sql")

    private val rights: Map<String, Set<TableRight>> = mapOf(
        "tenants" to kept,
        "accounts" to changed,
        "identifiers" to changed,
        "attributes" to changed,
        "passwords" to changed,
        "authenticators" to changed,
        "passkeys" to changed,
        "recovery_codes" to changed,
        "sessions" to changed,
        "devices" to changed,
        "attempts" to changed,
        "tickets" to changed,
        "throttles" to changed,
        "messages" to changed,
        "audit" to appended,
        "keysets" to changed,
        "clients" to changed,
        "client_secrets" to changed,
        "client_assertions" to changed,
        "authorizations" to changed,
        "consents" to changed,
        "grants" to changed,
        "codes" to changed,
        "changes" to changed,
        "permissions" to kept,
        "policies" to appended,
        "units" to changed,
        "groups" to changed,
        "members" to changed,
        "assignments" to kept,
    )

    val part: SchemaPart = SchemaPart(
        name = "accounts",
        schema = Identifier("kortex_auth"),
        source = classpath(AuthSchema::class.java.classLoader, scripts.map { script -> "kortex-auth/$script" }),
        rights = rights.mapKeys { (table, _) -> Identifier(table) },
    )
}
