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
import com.davils.kheck.core.sink.custom.sink
import com.davils.kheck.testing.CapturingSink
import com.davils.kollect.core.health.HealthStatus
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.postgres.fixture.Servers
import com.davils.kortex.addon.postgres.fixture.TestDatabase
import com.davils.kortex.core.configuration.IdentityMaterial
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.fixture.server.PostgresAccount
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.credentials.Credentials
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.migration.inMemory
import com.davils.kostgres.outbox.Publisher
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val patience: Duration = 20.seconds
private const val NAME: String = "kortex"
private const val WHO: String = "select current_user as name, ssl from pg_stat_ssl where pid = pg_backend_pid()"

private fun phraseOf(account: PostgresAccount): SecretText = SecretText.of(account.phrase)

private fun CapturingSink.migrated(): Set<String> {
    val migrated = records.filter { record -> record.message == MIGRATED }
    return migrated.map { record -> "${record.fields["database"]}".trim('"') }.toSet()
}

private fun PostgresBuilder.describe(tested: TestDatabase) {
    val source = inMemory { sql(version = "1", description = "create nothing") { "select 1" } }
    val described = Credentials.Password(tested.account.owner, phraseOf(tested.account))
    database {
        applicationName = NAME
        endpoint {
            port = Port(tested.server.port)
            database = tested.account.database
        }
        credentials(user = tested.account.owner, password = phraseOf(tested.account))
        tls { context = tested.server.pki.context(role = TlsRole.Client) }
    }
    migrations {
        this.source = source
        migrator { owner = described }
    }
    outbox { publisher = Publisher { } }
}

private suspend fun PostgresSession.who(): String? {
    val answer = database.transaction {
        single(statement(WHO)) { row -> "${row["name", SqlType.Text]} ${row["ssl", SqlType.Bool]}" }.bind()
    }
    return answer.getOrNull()
}

private suspend fun ServiceWitness.status(): HealthStatus = health("postgres").status

private const val CERTIFIED: String = "certified"
private const val CERTIFICATES: String = "client.crt"
private const val KEY: String = "client.key"
private const val SINK: String = "memory"
private const val REPORTING: String = "reporting"
private const val MIGRATED: String = "The schema is at the version the service needs"

class PostgresStartTest : FunSpec({
    context("the addon Postgres") {
        test("reaches the database over verified TLS and closes it when the service stops") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            val witness = ServiceWitness()
            val hosted: HostBuilder.() -> Unit = {
                witness.installIn(this)
                tested.install(this, prepared)
            }
            val session = withTestService(configure = { kaddon(hosted) }) { service ->
                val found = checkNotNull(service.addon(Postgres))
                found.who() shouldBe "${tested.account.user} true"
                witness.status() shouldBe HealthStatus.Up
                found.toString() shouldContain "PostgresSession(postgres"
                found
            }
            session.who() shouldBe null
        }

        test("is described in code as well, next to a second database, and logs without a secret") {
            val main = TestDatabase(Servers.shared())
            val second = TestDatabase(Servers.shared())
            val sink = CapturingSink()
            val hosted: HostBuilder.() -> Unit = {
                install(Logging) { kheck { sink(SINK, sink) } }
                install(Postgres) { describe(main) }
                install(postgres(REPORTING)) { describe(second) }
            }
            withTestService(configure = { kaddon(hosted) }) { service ->
                service.addon(Postgres)?.who() shouldBe "${main.account.owner} true"
                service.addon(postgres(REPORTING))?.who() shouldBe "${second.account.owner} true"
                eventually(patience) { sink.migrated() shouldBe setOf("postgres", "postgres-$REPORTING") }
            }
            sink.records.joinToString() shouldNotContain main.account.phrase
        }

        test("logs in with a certificate") {
            val server = Servers.shared()
            val tested = TestDatabase(server)
            server.execute("create role $CERTIFIED login")
            val described = IdentityMaterial(certificates = CERTIFICATES, key = KEY)
            val certified = server.pki.client(CERTIFIED)
            tested.materials.identity(certificates = CERTIFICATES, key = KEY, identity = certified)
            val model = PostgresModel(
                applicationName = NAME,
                endpoint = tested.endpoint,
                credentials = PostgresCredentialsModel(user = CERTIFIED),
                tls = TlsMaterial(identity = described, anchorNames = listOf(TestDatabase.ANCHOR)),
                rotationInterval = 1.seconds,
            )
            val prepared = tested.prepared(model)
            val sink = CapturingSink()
            val hosted: HostBuilder.() -> Unit = {
                install(Logging) { kheck { sink(SINK, sink) } }
                tested.install(this, prepared)
            }
            withTestService(configure = { kaddon(hosted) }) { service ->
                service.addon(Postgres)?.who() shouldBe "$CERTIFIED true"
                val next = server.pki.client(CERTIFIED)
                tested.materials.identity(certificates = CERTIFICATES, key = KEY, identity = next)
                eventually(patience) { sink.messages shouldContain "New certificates of the database are in use" }
                service.addon(Postgres)?.who() shouldBe "$CERTIFIED true"
            }
        }

        test("refuses a wrong password, a foreign server and pending migrations without telling a secret") {
            val tested = TestDatabase(Servers.shared())
            val pending = tested.prepared(tested.model())
            val source = inMemory { sql(version = "1", description = "create nothing") { "select 1" } }
            val validated = refusalOf {
                tested.install(this, pending) {
                    migrations {
                        mode = MigrationMode.Validate
                        this.source = source
                    }
                }
            }
            validated shouldContain "1 migrations are pending"
            tested.materials.secret(name = TestDatabase.SERVICE, text = "another-phrase")
            val wrong = tested.prepared(tested.model())
            val refused = refusalOf { tested.install(this, wrong) }
            refused shouldContain "could not be reached"
            refused shouldNotContain "another-phrase"
            tested.materials.anchor(TestDatabase.ANCHOR, TestPki.create().anchor)
            val foreign = tested.prepared(tested.model())
            refusalOf { tested.install(this, foreign) } shouldContain "could not be reached"
        }

        test("starts without the database when that is allowed, and is down") {
            val tested = TestDatabase(Servers.shared())
            val model = PostgresModel(
                applicationName = NAME,
                endpoint = PostgresEndpointModel(port = 1, database = "absent"),
                credentials = tested.service,
                tls = tested.tls,
                isConnectedOnStart = false,
            )
            val prepared = tested.prepared(model)
            val witness = ServiceWitness()
            val hosted: HostBuilder.() -> Unit = {
                witness.installIn(this)
                tested.install(this, prepared)
            }
            withTestService(configure = { kaddon(hosted) }) { service ->
                service.addon(Postgres) shouldNotBe null
                witness.status() shouldBe HealthStatus.Down
            }
        }

        test("becomes healthy once the database is there") {
            val tested = TestDatabase(Servers.shared())
            val late = "${tested.account.database}_late"
            val model = PostgresModel(
                applicationName = NAME,
                endpoint = PostgresEndpointModel(port = tested.server.port, database = late),
                credentials = tested.service,
                tls = tested.tls,
                isConnectedOnStart = false,
            )
            val prepared = tested.prepared(model)
            val witness = ServiceWitness()
            val hosted: HostBuilder.() -> Unit = {
                witness.installIn(this)
                tested.install(this, prepared)
            }
            withTestService(configure = { kaddon(hosted) }) { service ->
                witness.status() shouldBe HealthStatus.Down
                tested.server.execute("create database $late")
                eventually(patience) { witness.status() shouldBe HealthStatus.Up }
                service.addon(Postgres)?.who() shouldBe "${tested.account.user} true"
            }
        }
    }
})
