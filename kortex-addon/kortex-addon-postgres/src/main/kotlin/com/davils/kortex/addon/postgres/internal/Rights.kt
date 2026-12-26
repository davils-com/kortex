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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.postgres.SchemaPart
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.name.QualifiedName
import com.davils.kostgres.core.statement.statement

internal class Rights(private val database: Database, private val grantee: Identifier) {
    suspend fun outbox(schema: Identifier) {
        val tables = OUTBOX.joinToString { name -> "${schema.quoted}.$name" }
        grant(part = "outbox", rights = listOf("usage on schema ${schema.quoted}", "$WRITE on $tables"))
    }

    suspend fun coordination(tables: CoordinationTables) {
        val rights = listOf(
            "usage on schema ${tables.schema.quoted}",
            "usage on sequence ${tables.fences}",
            "$WRITE on ${tables.leases.quoted}, ${tables.claims.quoted}, ${tables.records.quoted}",
        )
        grant(part = "coordination", rights = rights)
    }

    suspend fun part(part: SchemaPart) {
        val schema = part.schema
        val rights = part.rights.map { (table, granted) ->
            val names = granted.joinToString { right -> right.name.lowercase() }
            "$names on ${QualifiedName(schema, table).quoted}"
        }
        grant(part = part.name, rights = listOf("usage on schema ${schema.quoted}") + rights)
    }

    private suspend fun grant(part: String, rights: List<String>) {
        val outcome = database.transaction {
            execute(statement(LOCK)).bind()
            rights.forEach { right -> execute(statement("grant $right to ${grantee.quoted}")).bind() }
        }
        val failure = (outcome as? Outcome.Failure)?.failure ?: return
        throw StartRefusedException("The owner cannot grant the use of the $part: ${failure.message}")
    }

    private companion object {
        private const val LOCK: String = "select pg_advisory_xact_lock(hashtextextended('kortex.rights', 0))"
        private const val WRITE: String = "select, insert, update, delete"
        private val OUTBOX: List<String> = listOf("outbox_message", "outbox_dead_letter", "inbox_message")
    }
}
