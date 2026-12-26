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

package com.davils.kortex.addon.postgres.internal

import com.davils.kostgres.core.Database
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.migration.Migrator
import com.davils.kostgres.migration.inMemory
import com.davils.kostgres.migration.migrator

private const val TERMINATOR: String = ";\n"
private const val NAME: String = "text not null check (char_length({}) between 1 and 128)"

internal class CoordinationTables(val schema: Identifier) {
    val leases: QualifiedName = QualifiedName(schema, Identifier("lease"))
    val claims: QualifiedName = QualifiedName(schema, Identifier("claim"))
    val records: QualifiedName = QualifiedName(schema, Identifier("record"))
    val fences: String = QualifiedName(schema, Identifier("fence")).quoted

    private val tables: List<String> = listOf(
        "create sequence $fences as bigint no cycle",
        "create table ${leases.quoted} (service ${text("service")}, lease ${text("lease")}, " +
            "holder ${text("holder")}, fence bigint not null, expires_at timestamptz not null, " +
            "primary key (service, lease))",
        "create table ${claims.quoted} (service ${text("service")}, lease ${text("lease")}, key ${text("key")}, " +
            "fence bigint not null, expires_at timestamptz not null, primary key (service, lease, key)) " +
            "with (autovacuum_vacuum_scale_factor = 0.01)",
        "create index claim_expires on ${claims.quoted} (service, expires_at)",
        "create table ${records.quoted} (service ${text("service")}, lease ${text("lease")}, key ${text("key")}, " +
            "fence bigint not null, value text not null check (char_length(value) <= 4096), " +
            "primary key (service, lease, key))",
    )

    private val script: String = tables.joinToString(separator = TERMINATOR, postfix = TERMINATOR)

    fun migrator(database: Database, owner: Credentials?): Migrator {
        val source = inMemory { sql(version = "1", description = "create the coordination") { script } }
        return database.migrator(source) {
            table = Identifier("coordination_history")
            schema = this@CoordinationTables.schema
            isSchemaCreated = true
            this.owner = owner
        }
    }

    private fun text(column: String): String = NAME.replace(oldValue = "{}", newValue = column)
}
