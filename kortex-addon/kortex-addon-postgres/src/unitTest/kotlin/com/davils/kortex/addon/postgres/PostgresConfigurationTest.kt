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

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.postgres.fixture.FullModels
import com.davils.kortex.addon.postgres.fixture.testMaterials
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.refusalOf
import com.davils.kostgres.migration.inMemory
import com.davils.kostgres.outbox.Publisher
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

private const val TOO_LONG: Int = 33
private const val ORDERS: String = "orders"
private const val LABEL: String = "postgres"
private const val INVALID_NAME: String = "kortex.postgres.invalid-name"

private fun codesOf(configure: PostgresBuilder.() -> Unit): Set<String> {
    val builder = PostgresBuilder(LABEL)
    builder.configure()
    val errors = builder.validate().errors
    return errors.map { violation -> violation.code.value }.toSet()
}

class PostgresConfigurationTest : FunSpec({
    context("the description of a database") {
        test("names what is missing or contradicts itself") {
            codesOf { } shouldBe setOf("kortex.postgres.missing-database")
            codesOf {
                database { }
                indicator = "Orders"
                drainTimeout = 6.minutes
                slowTransaction = Duration.ZERO
                migrations { }
            } shouldBe setOf(
                INVALID_NAME,
                "kortex.postgres.invalid-duration",
                "kortex.postgres.missing-migrations",
            )
            codesOf {
                database { }
                migrations {
                    mount = "Scripts"
                    directory = "/etc"
                    source = inMemory { }
                }
                coordination { schema = "" }
            } shouldBe setOf(
                "kortex.postgres.invalid-mount",
                "kortex.postgres.ambiguous-migrations",
                INVALID_NAME,
            )
        }

        test("accepts migrations without a source when a part has its own") {
            codesOf {
                database { }
                migrations { mode = MigrationMode.Off }
            } shouldBe emptySet()
            codesOf {
                database { }
                migrations { }
                outbox()
            } shouldBe emptySet()
        }

        test("shows what is switched on") {
            val builder = PostgresBuilder(LABEL)
            builder.impact = Impact.Degrading
            builder.database { }
            val bare = builder.build()
            bare.toString() shouldContain "migrations=none, outbox=none, coordination=none"
            val whole = PostgresBuilder(LABEL)
            whole.database { }
            whole.migrations { mount = "scripts" }
            whole.outbox()
            whole.coordination()
            val shown = whole.build().toString()
            shown shouldContain """migrations=MigrationsConfiguration(mode=Migrate, mount="scripts", directory="")"""
            shown shouldContain "outbox=PostgresOutboxConfiguration(hasPublisher=false)"
            shown shouldContain "isAsynchronousAllowed=false"
            val publishing = PostgresBuilder(LABEL)
            publishing.database { }
            publishing.outbox { publisher = Publisher { } }
            publishing.build().toString() shouldContain "hasPublisher=true"
        }
    }

    context("the addons and sections by name") {
        test("have ids of their own and refuse other names") {
            postgres("reporting").id.value shouldBe "com.davils.kortex.postgres.reporting"
            postgresSection("reporting").id shouldBe "postgres-reporting"
            PostgresEvent.topic("read-only").name.value shouldBe "kortex.postgres.read-only"
            shouldThrow<IllegalArgumentException> { PostgresEvent.topic("Postgres") }
            listOf("", "Reporting", "1st", "re_porting", "reporting-", "r".repeat(TOO_LONG)).forEach { name ->
                shouldThrow<IllegalArgumentException> { postgres(name) }
                shouldThrow<IllegalArgumentException> { postgresSection(name) }
            }
        }
    }

    context("the start") {
        test("refuses the trust store of the JDK") {
            val context = TestPki.create().context(role = TlsRole.Client, isSystemIncluded = true)
            refusalOf {
                install(Postgres) {
                    database {
                        applicationName = ORDERS
                        endpoint { database = ORDERS }
                        credentials(user = ORDERS, password = SecretText.of(FullModels.PHRASE))
                        tls { this.context = context }
                    }
                }
            } shouldContain "trusts the store of the JDK"
        }

        test("refuses material that is missing before it starts") {
            val stored = MemoryMaterials()
            stored.anchor(FullModels.ANCHOR, TestPki.create().anchor)
            val model = PostgresModel(
                applicationName = ORDERS,
                endpoint = FullModels.endpoint,
                credentials = FullModels.credentials,
                tls = TlsMaterial(anchorNames = listOf(FullModels.ANCHOR)),
            )
            val outcome = PostgresSection.prepare(model, stored.materials())
            val failure = outcome.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure
            failure.toString() shouldContain "/credentials/passwordFile"
        }

        test("takes every value of the section") {
            val model = PostgresModel(
                applicationName = ORDERS,
                endpoint = FullModels.endpoint,
                credentials = FullModels.credentials,
                owner = PostgresCredentialsModel(user = "owner of orders", passwordFile = FullModels.SERVICE),
                tls = TlsMaterial(anchorNames = listOf(FullModels.ANCHOR)),
                migrations = FullModels.migrating,
                outbox = PostgresOutboxModel(isEnabled = true),
                coordination = PostgresCoordinationModel(isEnabled = true, schema = "leases"),
            )
            listOf(model, FullModels.model).forEach { full ->
                val prepared = PostgresSection.prepare(full, testMaterials())
                val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<PostgresBuilder>>>()
                val builder = PostgresBuilder(LABEL)
                configured.value.applyTo(builder)
                val built = builder.build()
                val isMigrated = full === model
                (built.migrations?.mount == "scripts") shouldBe isMigrated
                (built.coordination?.schema == "leases") shouldBe isMigrated
            }
        }

        test("grants nothing to a role of the service that is no identifier") {
            val login = PostgresCredentialsModel(user = "", passwordFile = FullModels.SERVICE)
            val model = PostgresModel(
                applicationName = ORDERS,
                endpoint = FullModels.endpoint,
                credentials = login,
                owner = FullModels.credentials,
                tls = TlsMaterial(anchorNames = listOf(FullModels.ANCHOR)),
            )
            val prepared = PostgresSection.prepare(model, testMaterials())
            prepared.shouldBeInstanceOf<Outcome.Success<Configured<PostgresBuilder>>>()
        }
    }
})
