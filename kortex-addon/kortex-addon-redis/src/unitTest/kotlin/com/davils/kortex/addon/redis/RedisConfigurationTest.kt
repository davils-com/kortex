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

package com.davils.kortex.addon.redis

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.redis.fixture.ANCHOR
import com.davils.kortex.addon.redis.fixture.PHRASE
import com.davils.kortex.addon.redis.fixture.testMaterials
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.refusalOf
import com.davils.krypt.core.SecretText
import com.davils.krypt.tls.TlsRole
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.minutes

private const val TOO_LONG: Int = 33
private const val HERE: String = "localhost"
private const val LABEL: String = "redis"
private const val CACHE: String = "products"

private fun codesOf(configure: RedisBuilder.() -> Unit): Set<String> {
    val builder = RedisBuilder(LABEL)
    builder.configure()
    val errors = builder.validate().errors
    return errors.map { violation -> violation.code.value.removePrefix("kortex.redis.") }.toSet()
}

class RedisConfigurationTest : FunSpec({
    context("the description of a Redis") {
        test("names what is missing or contradicts itself") {
            codesOf { } shouldBe setOf("missing-client")
            codesOf {
                client { }
                cluster { }
                sentinel { }
                indicator = "Orders"
                drainTimeout = 6.minutes
                cache("Products")
                pubSub()
            } shouldBe setOf("ambiguous-topology", "invalid-name", "invalid-duration", "single-required")
        }

        test("shows what is switched on") {
            val builder = RedisBuilder(LABEL)
            builder.client { }
            builder.impact = Impact.Degrading
            builder.cache(CACHE)
            builder.cache(CACHE) { maxEntries = 1 }
            val built = builder.build()
            built.topology shouldBe RedisTopology.Single
            built.caches shouldBe setOf(CACHE)
            built.toString() shouldContain "topology=Single, caches=[products], isSubscribing=false, impact=Degrading"
        }
    }

    context("the addons and sections by name") {
        test("have ids of their own and refuse other names") {
            redis("sessions").id.value shouldBe "com.davils.kortex.redis.sessions"
            redisSection("sessions").id shouldBe "redis-sessions"
            RedisEvent.topic("read-only").name.value shouldBe "kortex.redis.read-only"
            shouldThrow<IllegalArgumentException> { RedisEvent.topic("Redis") }
            listOf("", "Sessions", "1st", "ses_sions", "sessions-", "r".repeat(TOO_LONG)).forEach { name ->
                shouldThrow<IllegalArgumentException> { redis(name) }
                shouldThrow<IllegalArgumentException> { redisSection(name) }
            }
        }
    }

    context("the start") {
        test("refuses the trust store of the JDK and an invalid description of a node") {
            val trusting = TestPki.create().context(role = TlsRole.Client, isSystemIncluded = true)
            refusalOf {
                install(Redis) {
                    client {
                        endpoint { host = HERE }
                        credentials(username = null, password = SecretText.of(PHRASE))
                        tls { context = trusting }
                    }
                }
            } shouldContain "tls"
            refusalOf {
                install(Redis) {
                    isConnectedOnStart = false
                    client { pool { maxSize = 0 } }
                    cluster { seed(HERE) }
                }
            } shouldContain "maxSize"
            refusalOf {
                install(Redis) {
                    isConnectedOnStart = false
                    client { tls { isDisabled = true } }
                    sentinel {
                        sentinel(HERE)
                        watch { pool { maxSize = 0 } }
                    }
                }
            } shouldContain "maxSize"
        }

        test("refuses material that is missing before it starts") {
            val model = RedisModel(
                addressNames = listOf(HERE),
                credentials = RedisCredentialsModel(passwordFile = "absent"),
                tls = TlsMaterial(anchorNames = listOf(ANCHOR)),
            )
            val outcome = RedisSection.prepare(model, testMaterials())
            val failure = outcome.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure
            failure.toString() shouldContain "/credentials/passwordFile"
        }

        test("takes every value of the section") {
            val model = RedisModel(
                topology = RedisTopology.Sentinel,
                addressNames = listOf(HERE),
                master = "orders",
                tls = TlsMaterial(anchorNames = listOf(ANCHOR)),
                isConnectedOnStart = false,
                isDiagnosed = true,
            )
            val prepared = RedisSection.prepare(model, testMaterials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<RedisBuilder>>>()
            val builder = RedisBuilder(LABEL)
            configured.value.applyTo(builder)
            val built = builder.build()
            built.topology shouldBe RedisTopology.Sentinel
            built.isDiagnosed shouldBe true
            built.isConnectedOnStart shouldBe false
        }
    }
})
