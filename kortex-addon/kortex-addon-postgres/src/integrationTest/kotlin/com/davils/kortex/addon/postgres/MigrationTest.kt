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

import com.davils.kaddon.core.HostBuilder
import com.davils.katalog.core.memory.MemoryProvider
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.testing.ProviderSeed
import com.davils.katalog.testing.seed
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.postgres.fixture.Servers
import com.davils.kortex.addon.postgres.fixture.TestDatabase
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.statement.statement
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val MOUNT: String = "scripts"
private const val DIRECTORY: String = "db/migration"
private const val FAILED: String = "The migration of the application failed"
private const val NO_TEXT: Byte = -1
private const val NOTHING: String = "select 1;"
private const val FIRST: String = "$DIRECTORY/V1__create_payment.sql"

private suspend fun written(texts: Map<String, String>): MemoryProvider {
    val provider = memoryProvider()
    provider.seed(ProviderSeed(files = texts.mapValues { (_, text) -> text.encodeToByteString() }))
    return provider
}

private fun HostBuilder.mounted(provider: MemoryProvider) {
    install(FileSystem) { katalog { mount(Scheme.of(MOUNT)) { memory(provider) } } }
}

private fun creating(user: String): String =
    "create table payment (id bigint primary key); grant select, insert on payment to $user;"

private fun PostgresBuilder.migrating(at: String = DIRECTORY, mode: MigrationMode = MigrationMode.Migrate) {
    migrations {
        this.mode = mode
        mount = MOUNT
        directory = at
    }
}

class MigrationTest : FunSpec({
    context("the migrations of a mount") {
        test("run once as the owner, so that the service cannot change the schema") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            val second = "$DIRECTORY/V1_1__add_amount.sql"
            val scripts = mapOf(
                FIRST to creating(tested.account.user),
                second to "alter table payment add amount bigint not null default 0;",
                "$DIRECTORY/readme.md" to "no script",
            )
            repeat(2) { round ->
                val provider = written(scripts)
                val hosted: HostBuilder.() -> Unit = {
                    mounted(provider)
                    tested.install(this, prepared) { migrating() }
                }
                withTestService(configure = { kaddon(hosted) }) { service ->
                    val session = checkNotNull(service.addon(Postgres))
                    val migrator = checkNotNull(session.migrator)
                    val plan = migrator.plan().getOrNull()
                    plan?.version shouldBe "1.1"
                    plan?.isCurrent shouldBe true
                    val insert = statement("insert into payment (id, amount) values (:id, 5)") {
                        long(name = "id", value = round.toLong())
                    }
                    session.database.transaction { execute(insert).bind() }.getOrNull() shouldBe 1L
                    val change = statement("alter table payment add hidden bigint")
                    session.database.transaction { execute(change).bind() }.failureOrNull() shouldNotBe null
                }
            }
            val current = written(scripts)
            val validating: HostBuilder.() -> Unit = {
                mounted(current)
                tested.install(this, prepared) { migrating(mode = MigrationMode.Validate) }
            }
            withTestService(configure = { kaddon(validating) }) { service ->
                service.addon(Postgres)?.toString() shouldContain "PostgresSession(postgres"
            }
            val changed = scripts + (FIRST to NOTHING)
            val altered = written(changed)
            refusalOf {
                mounted(altered)
                tested.install(this, prepared) { migrating() }
            } shouldContain FAILED
            val drifted = written(changed)
            refusalOf {
                mounted(drifted)
                tested.install(this, prepared) { migrating(mode = MigrationMode.Validate) }
            } shouldContain "1 were changed or removed"
        }

        test("refuse the start when a script fails, is misnamed or is missing") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            val broken = written(mapOf(FIRST to "create nonsense;"))
            refusalOf {
                mounted(broken)
                tested.install(this, prepared) { migrating() }
            } shouldContain FAILED
            val misnamed = written(mapOf("$DIRECTORY/create.sql" to NOTHING))
            refusalOf {
                mounted(misnamed)
                tested.install(this, prepared) { migrating() }
            } shouldContain "\"create.sql\" is not named V<version>__<description>.sql"
            val unversioned = written(mapOf("$DIRECTORY/V1..2__create.sql" to NOTHING))
            refusalOf {
                mounted(unversioned)
                tested.install(this, prepared) { migrating() }
            } shouldContain "\"V1..2__create.sql\" is not named V<version>__<description>.sql"
            val unreadable = memoryProvider()
            unreadable.seed(ProviderSeed(files = mapOf(FIRST to ByteString(NO_TEXT))))
            refusalOf {
                mounted(unreadable)
                tested.install(this, prepared) { migrating() }
            } shouldContain "\"V1__create_payment.sql\" is not UTF-8 text"
            val elsewhere = written(mapOf(FIRST to NOTHING))
            refusalOf {
                mounted(elsewhere)
                tested.install(this, prepared) { migrating(at = "absent") }
            } shouldContain "cannot be read"
            refusalOf {
                install(FileSystem)
                tested.install(this, prepared) { migrating() }
            } shouldContain "The migrations name the mount scripts, which does not exist"
        }
    }
})
