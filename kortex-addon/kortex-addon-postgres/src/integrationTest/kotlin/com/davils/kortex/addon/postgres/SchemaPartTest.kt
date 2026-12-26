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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.postgres.fixture.Servers
import com.davils.kortex.addon.postgres.fixture.TestDatabase
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.migration.MigrationSource
import com.davils.kostgres.migration.inMemory
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain

private const val TRAIL: String = "trail"
private const val CREATE: String = "create table ledger.trail (id bigint primary key);"
private const val DESCRIPTION: String = "create the trail"

private fun source(script: String = CREATE): MigrationSource =
    inMemory { sql(version = "1", description = DESCRIPTION) { script } }

private fun partOf(source: MigrationSource = source()): SchemaPart = SchemaPart(
    name = TRAIL,
    schema = Identifier("ledger"),
    source = source,
    rights = mapOf(Identifier(TRAIL) to setOf(TableRight.Select, TableRight.Insert)),
)

class SchemaPartTest : FunSpec({
    context("the schema of another addon") {
        test("is created by the owner, and the service gets the rights of the part and no other") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            withTestService(configure = { kaddon { tested.install(this, prepared) } }) { service ->
                val session = checkNotNull(service.addon(Postgres))
                shouldThrow<StartRefusedException> { session.migrate(partOf(), MigrationMode.Validate) }
                    .message shouldContain "The schema of the trail is not the one the service needs"
                repeat(2) { session.migrate(partOf()) }
                session.migrate(partOf(), MigrationMode.Validate)
                val add = statement("insert into ledger.trail (id) values (1)")
                session.database.transaction { execute(add).bind() }.getOrNull() shouldBe 1L
                listOf(
                    "delete from ledger.trail",
                    "update ledger.trail set id = 2",
                    "create table ledger.other (id bigint)",
                ).forEach { refused ->
                    session.database.transaction { execute(statement(refused)).bind() }.failureOrNull() shouldNotBe null
                }
                val drifted = partOf(source("select 1;"))
                shouldThrow<StartRefusedException> { session.migrate(drifted) }
                    .message shouldContain "The migration of the trail failed"
                session.migrate(drifted, MigrationMode.Off)
            }
        }
    }

    context("the schema of another addon without an owner") {
        test("is created by the service itself and refused once the database is closed") {
            val tested = TestDatabase(Servers.shared())
            val model = PostgresModel(
                applicationName = "kortex",
                endpoint = tested.endpoint,
                credentials = tested.owner,
                tls = tested.tls,
            )
            val prepared = tested.prepared(model)
            val sessions = mutableListOf<PostgresSession>()
            withTestService(configure = { kaddon { tested.install(this, prepared) } }) { service ->
                val session = checkNotNull(service.addon(Postgres))
                session.migrate(partOf())
                val add = statement("insert into ledger.trail (id) values (1)")
                session.database.transaction { execute(add).bind() }.getOrNull() shouldBe 1L
                sessions += session
            }
            shouldThrow<StartRefusedException> { sessions.single().migrate(partOf()) }
                .message shouldContain "The database could not be reached"
        }
    }

    context("a part") {
        test("needs a name and shows no scripts") {
            partOf().toString() shouldBe "SchemaPart(trail, ledger)"
            shouldThrow<IllegalArgumentException> {
                SchemaPart(name = " ", schema = Identifier("ledger"), source = source(), rights = emptyMap())
            }
        }
    }
})
