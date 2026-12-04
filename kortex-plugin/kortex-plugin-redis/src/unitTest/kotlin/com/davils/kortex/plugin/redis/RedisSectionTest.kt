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

package com.davils.kortex.plugin.redis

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
import com.davils.kredis.core.Client
import com.davils.krypt.keystore.material.MaterialFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val ANCHOR: String = "redis/ca.pem"
private const val HOST: String = "cache.internal"
private const val USER: String = "orders"
private const val PHRASE: String = "phrase-for-tests"
private const val PORT: Int = 6380
private const val DATABASE: Int = 2
private const val POOL_SIZE: Int = 16
private const val SERVER_LINE: String = "endpoint: {host: $HOST, port: $PORT, database: $DATABASE}"
private const val IDLE_LINE: String = "connectOnStart: false"
private const val PLAINTEXT_LINE: String = "plaintext: true"
private const val TLS_LINE: String = "tls:"

private suspend fun materialsOf(): MemoryMaterials {
    val source = MemoryMaterials()
    source.anchor(name = ANCHOR, anchor = TestPki.create().anchor)
    return source
}

private fun Outcome<Configured<RedisBuilder>, SectionFailure>.configured(): Configured<RedisBuilder> =
    shouldBeInstanceOf<Outcome.Success<Configured<RedisBuilder>>>().value

private suspend fun clientOf(configured: Configured<RedisBuilder>): Client =
    withTestService(configure = { install(Redis, configured) }) { tested -> checkNotNull(tested.plugin(Redis)) }

class RedisSectionTest : FunSpec({
    context("the section redis") {
        test("configures the client of a service with its server, credentials, key material, pool and timeouts") {
            val text = yamlOf(
                SERVER_LINE,
                "user: $USER",
                "password: ${'$'}{env:REDIS_PASSWORD}",
                TLS_LINE,
                "  anchors: [$ANCHOR]",
                "  serverName: $HOST",
                "pool: {maxSize: $POOL_SIZE, minIdle: 2, borrowTimeout: 2s}",
                "timeouts: {connect: 3s, command: 1s}",
                IDLE_LINE,
                "drainTimeout: 10s",
            )
            val variables = environment { variable(name = "REDIS_PASSWORD", value = PHRASE) }
            val model = RedisSection.definition.valueOf(text, variables)
            model.toString() shouldNotContain PHRASE
            val configured = RedisSection.prepare(model, materialsOf().materials()).configured()
            val configuration = clientOf(configured).configuration
            configuration.endpoint.port.value shouldBe PORT
            configuration.endpoint.database shouldBe DATABASE
            configuration.pool.maxSize shouldBe POOL_SIZE
            configuration.pool.minIdle shouldBe 2
            configuration.pool.borrowTimeout shouldBe 2.seconds
            configuration.connection.connectTimeout shouldBe 3.seconds
            configuration.connection.commandTimeout shouldBe 1.seconds
            configuration.tls.isEnabled shouldBe true
            configuration.tls.serverName shouldBe HOST
            checkNotNull(configuration.tls.context).configuration.identities shouldBe emptyList()
            configuration.credentials shouldNotBe null
        }

        test("leaves TLS off, loads no key material and sends no credentials without a password") {
            val model = RedisSection.definition.valueOf(yamlOf(SERVER_LINE, PLAINTEXT_LINE, IDLE_LINE))
            val configured = RedisSection.prepare(model, MemoryMaterials().materials()).configured()
            val configuration = clientOf(configured).configuration
            configuration.tls.isDisabled shouldBe true
            configuration.tls.context shouldBe null
            configuration.credentials shouldBe null
            configuration.isPlaintextCredentialsAllowed shouldBe true
            RedisSection.isPlaintext(model) shouldBe true
        }

        test("reports missing key material at the place of the material") {
            val model = RedisSection.definition.valueOf(yamlOf(SERVER_LINE, TLS_LINE, "  anchors: [missing.pem]"))
            val failure = RedisSection.prepare(model, MemoryMaterials().materials())
            failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems shouldBe
                listOf(SectionProblem.Material(at = "/tls/anchors", failure = MaterialFailure.Missing))
        }

        test("refuses a blank host, a port out of range, a negative database and a user without a password") {
            val text = yamlOf("endpoint: {host: '', port: 0, database: -1}", "user: $USER")
            val rejected = RedisSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING_HOST,
                ViolationCodes.INVALID_PORT,
                ViolationCodes.INVALID_DATABASE,
                ViolationCodes.MISSING_PASSWORD,
            )
            val beyond = RedisSection.definition.resolutionOf("endpoint: {port: 70000}")
            val refused = beyond.shouldBeInstanceOf<Resolution.Rejected>().diagnostics.filter { found -> found.isError }
            refused.map { diagnostic -> diagnostic.code } shouldBe listOf(ViolationCodes.INVALID_PORT)
        }
    }

    context("the model of the section") {
        test("reads and writes every field and shows no password") {
            val server = RedisEndpoint(host = HOST, port = PORT, database = DATABASE)
            val pool = RedisPool(
                maxSize = POOL_SIZE,
                minIdle = 2,
                borrowTimeout = 2.seconds,
                maxAge = 3_600.seconds,
                maxIdle = 60.seconds,
            )
            val timeouts = RedisTimeouts(connect = 1.seconds, command = 2.seconds)
            val revealed = RedisModel(
                endpoint = server,
                user = USER,
                tls = TlsMaterial(serverName = HOST),
                isPlaintext = true,
                pool = pool,
                timeouts = timeouts,
                isConnectedOnStart = false,
                drainTimeout = 10.seconds,
            )
            checkRoundTrips(RedisEndpoint.serializer(), empty = RedisEndpoint(), full = server)
            checkRoundTrips(RedisPool.serializer(), empty = RedisPool(), full = pool)
            checkRoundTrips(RedisTimeouts.serializer(), empty = RedisTimeouts(), full = timeouts)
            checkRoundTrips(RedisModel.serializer(), empty = RedisModel(), full = revealed)
            val locked = RedisModel(endpoint = server, user = USER, password = Secret(PHRASE))
            locked shouldBe RedisModel(endpoint = server, user = USER, password = Secret(PHRASE))
            locked.hashCode() shouldBe RedisModel(endpoint = server, user = USER, password = Secret(PHRASE)).hashCode()
            locked shouldNotBe revealed
            locked shouldNotBe USER
            locked.toString() shouldNotContain PHRASE
            locked.toString() shouldContain "user=\"$USER\""
            RedisModel().toString() shouldContain "user=none, password=none"
            RedisModel(user = USER).user shouldBe USER
            RedisModel(password = Secret(PHRASE)).user shouldBe null
            server.hashCode() shouldBe RedisEndpoint(host = HOST, port = PORT, database = DATABASE).hashCode()
            server shouldNotBe USER
            server.toString() shouldBe "RedisEndpoint(host=\"$HOST\", port=$PORT, database=$DATABASE)"
            pool shouldNotBe USER
            pool.hashCode() shouldBe revealed.pool.hashCode()
            pool.toString() shouldContain "maxSize=$POOL_SIZE"
            timeouts shouldNotBe USER
            timeouts.hashCode() shouldBe revealed.timeouts.hashCode()
            timeouts.toString() shouldBe "RedisTimeouts(connect=1s, command=2s)"
        }
    }
})
