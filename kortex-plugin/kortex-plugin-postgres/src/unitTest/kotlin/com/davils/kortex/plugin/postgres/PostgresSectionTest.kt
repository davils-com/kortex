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

package com.davils.kortex.plugin.postgres

import com.davils.kaml.serialization.yamlFormat
import com.davils.knot.environment.environment
import com.davils.konfig.core.resolve.Resolution
import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.SectionProblem
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.core.configuration.install
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.Database
import com.davils.krypt.keystore.material.MaterialFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val ANCHOR: String = "postgres/ca.pem"
private const val HOST: String = "db.internal"
private const val STANDBY: String = "db-standby.internal"
private const val NAME: String = "orders"
private const val PHRASE: String = "phrase-for-tests"
private const val PORT: Int = 6432
private const val POOL_SIZE: Int = 20
private const val DATABASE_LINE: String = "endpoint: {database: $NAME}"
private const val APPLICATION_LINE: String = "applicationName: $NAME"
private const val USER_LINE: String = "user: $NAME"
private const val SERVERS_LINE: String = "endpoint: {host: $HOST, port: $PORT, database: $NAME, failover: [$STANDBY]}"
private const val PLAINTEXT_LINE: String = "plaintext: true"
private const val PASSWORD_LINE: String = "password: $PHRASE"
private const val IDLE_LINE: String = "connectOnStart: false"

private val format = yamlFormat { isDefaultEncoded = false }

private val defaults = yamlFormat { isDefaultEncoded = true }

private suspend fun materialsOf(): MemoryMaterials {
    val source = MemoryMaterials()
    source.anchor(name = ANCHOR, anchor = TestPki.create().anchor)
    return source
}

private fun Outcome<Configured<PostgresBuilder>, SectionFailure>.configured(): Configured<PostgresBuilder> =
    shouldBeInstanceOf<Outcome.Success<Configured<PostgresBuilder>>>().value

private suspend fun databaseOf(configured: Configured<PostgresBuilder>): Database =
    withTestService(configure = { install(Postgres, configured) }) { tested -> checkNotNull(tested.plugin(Postgres)) }

class PostgresSectionTest : FunSpec({
    context("the section postgres") {
        test("configures the database of a service with its servers, key material, pool and timeouts") {
            val text = yamlOf(
                APPLICATION_LINE,
                SERVERS_LINE,
                USER_LINE,
                "password: ${'$'}{env:POSTGRES_PASSWORD}",
                "tls:",
                "  anchors: [$ANCHOR]",
                "pool: {maxSize: $POOL_SIZE, minIdle: 2, borrowTimeout: 4s}",
                "timeouts: {connect: 3s, socket: 90s}",
                IDLE_LINE,
                "drainTimeout: 10s",
            )
            val variables = environment { variable(name = "POSTGRES_PASSWORD", value = PHRASE) }
            val model = PostgresSection.definition.valueOf(text, variables)
            model.toString() shouldNotContain PHRASE
            val database = databaseOf(PostgresSection.prepare(model, materialsOf().materials()).configured())
            val configuration = database.configuration
            configuration.applicationName shouldBe NAME
            val addresses = configuration.endpoint.addresses
            addresses.map { address -> address.host.authority to address.port.value } shouldBe
                listOf(HOST to PORT, STANDBY to PORT)
            configuration.endpoint.database shouldBe NAME
            configuration.pool.maxSize shouldBe POOL_SIZE
            configuration.pool.minIdle shouldBe 2
            configuration.pool.borrowTimeout shouldBe 4.seconds
            configuration.connection.connectTimeout shouldBe 3.seconds
            configuration.connection.socketTimeout shouldBe 90.seconds
            configuration.tls.isEnabled shouldBe true
            checkNotNull(configuration.tls.context).configuration.identities shouldBe emptyList()
        }

        test("leaves TLS off and loads no key material when the section is plaintext") {
            val text = yamlOf(APPLICATION_LINE, DATABASE_LINE, USER_LINE, PASSWORD_LINE, PLAINTEXT_LINE, IDLE_LINE)
            val model = PostgresSection.definition.valueOf(text)
            val database = databaseOf(PostgresSection.prepare(model, MemoryMaterials().materials()).configured())
            database.configuration.tls.isDisabled shouldBe true
            database.configuration.tls.context shouldBe null
            database.configuration.isPlaintextPasswordAllowed shouldBe true
            PostgresSection.isPlaintext(model) shouldBe true
        }

        test("reports missing key material at the place of the material") {
            val text = yamlOf(APPLICATION_LINE, DATABASE_LINE, USER_LINE, "tls:", "  anchors: [missing.pem]")
            val model = PostgresSection.definition.valueOf(text)
            val failure = PostgresSection.prepare(model, MemoryMaterials().materials())
            failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems shouldBe
                listOf(SectionProblem.Material(at = "/tls/anchors", failure = MaterialFailure.Missing))
        }

        test("refuses a section without a database or a user, with a port out of range or a blank failover host") {
            val text = yamlOf("endpoint: {port: 70000, failover: ['']}")
            val rejected = PostgresSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING_APPLICATION_NAME,
                ViolationCodes.MISSING_DATABASE_NAME,
                ViolationCodes.MISSING_USER,
                ViolationCodes.INVALID_PORT,
                ViolationCodes.INVALID_FAILOVER,
            )
        }
    }

    context("the model of the section") {
        test("is read with every field left out and with every field set") {
            val empty = format.decodeFromString(PostgresModel.serializer(), "{}")
            empty shouldBe PostgresModel()
            val full = yamlOf(
                APPLICATION_LINE,
                SERVERS_LINE,
                USER_LINE,
                PASSWORD_LINE,
                "tls: {serverName: $HOST}",
                PLAINTEXT_LINE,
                "pool: {maxSize: $POOL_SIZE, minIdle: 2, borrowTimeout: 2s, maxLifetime: 1h, idleTimeout: 1m}",
                "timeouts: {connect: 1s, login: 2s, socket: 3s}",
                IDLE_LINE,
                "drainTimeout: 10s",
            )
            val model = format.decodeFromString(PostgresModel.serializer(), full)
            val pool = PostgresPool(
                maxSize = POOL_SIZE,
                minIdle = 2,
                borrowTimeout = 2.seconds,
                maxLifetime = 3_600.seconds,
                idleTimeout = 60.seconds,
            )
            val timeouts = PostgresTimeouts(connect = 1.seconds, login = 2.seconds, socket = 3.seconds)
            val servers = PostgresEndpoint(host = HOST, port = PORT, database = NAME, failoverHosts = listOf(STANDBY))
            model shouldBe PostgresModel(
                applicationName = NAME,
                endpoint = servers,
                user = NAME,
                password = Secret(PHRASE),
                tls = TlsMaterial(serverName = HOST),
                isPlaintext = true,
                pool = pool,
                timeouts = timeouts,
                isConnectedOnStart = false,
                drainTimeout = 10.seconds,
            )
            model.endpoint.failover shouldBe listOf(STANDBY)
            servers.hashCode() shouldBe model.endpoint.hashCode()
            servers shouldNotBe NAME
            servers.toString() shouldContain STANDBY
            format.decodeFromString(PostgresEndpoint.serializer(), "{}") shouldBe PostgresEndpoint()
            model.hashCode() shouldBe format.decodeFromString(PostgresModel.serializer(), full).hashCode()
            model shouldNotBe empty
            model shouldNotBe NAME
            pool shouldNotBe NAME
            timeouts shouldNotBe NAME
            pool.hashCode() shouldBe model.pool.hashCode()
            timeouts.hashCode() shouldBe model.timeouts.hashCode()
            model.toString() shouldNotContain PHRASE
            empty.toString() shouldContain "password=none"
            pool.toString() shouldContain "maxSize=$POOL_SIZE"
            timeouts.toString() shouldContain "login=2s"
            format.decodeFromString(PostgresPool.serializer(), "{}") shouldBe PostgresPool()
            format.decodeFromString(PostgresTimeouts.serializer(), "{}") shouldBe PostgresTimeouts()
            format.encodeToString(PostgresModel.serializer(), empty).trim() shouldBe "{}"
            checkRoundTrips(PostgresPool.serializer(), empty = PostgresPool(), full = pool)
            checkRoundTrips(PostgresTimeouts.serializer(), empty = PostgresTimeouts(), full = timeouts)
            checkRoundTrips(PostgresEndpoint.serializer(), empty = PostgresEndpoint(), full = servers)
            val revealed = PostgresModel(applicationName = NAME, endpoint = servers, user = NAME, isPlaintext = true)
            checkRoundTrips(PostgresModel.serializer(), empty = PostgresModel(), full = revealed)
            format.encodeToString(PostgresModel.serializer(), model) shouldContain PLAINTEXT_LINE
            val partly = PostgresModel(
                pool = PostgresPool(maxSize = POOL_SIZE),
                timeouts = PostgresTimeouts(socket = 3.seconds),
            )
            format.encodeToString(PostgresModel.serializer(), partly) shouldContain "maxSize: $POOL_SIZE"
            defaults.encodeToString(PostgresModel.serializer(), empty) shouldContain "connectOnStart: true"
        }
    }
})
