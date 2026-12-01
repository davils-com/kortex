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

import com.davils.kollect.core.health.Impact
import com.davils.konnect.core.port.Port
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.testing.withTestService
import com.davils.kredis.core.ClientBuilder
import com.davils.kredis.core.ClientState
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlin.time.Duration

private const val LOOPBACK: String = "127.0.0.1"
private const val UNUSED_PORT: Int = 1

internal fun ClientBuilder.unreachable() {
    endpoint {
        host = LOOPBACK
        port = Port(UNUSED_PORT)
    }
    tls { isDisabled = true }
}

private val Indicators = createPlugin<List<IndicatorContribution>>(name = "indicators") {
    val contributed = collect(HealthIndicators)
    start { contributed.all() }
}

private fun refusalsOf(configure: RedisBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = RedisBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class RedisTest : FunSpec({
    context("the description") {
        test("needs one client, a drain timeout within its range and an indicator kollect accepts") {
            refusalsOf {
                drainTimeout = Duration.ZERO
                indicator = "Bad-Name"
            } shouldContainExactlyInAnyOrder listOf(
                "client" to ViolationCodes.MISSING_CLIENT,
                "drainTimeout" to ViolationCodes.INVALID_DURATION,
                "indicator" to ViolationCodes.INVALID_NAME,
            )
            refusalsOf {
                client { unreachable() }
                client { unreachable() }
                client { unreachable() }
                drainTimeout = RedisBuilder.MAX_DRAIN_TIMEOUT * 2
            } shouldContainExactlyInAnyOrder listOf(
                "client" to ViolationCode.DUPLICATE,
                "drainTimeout" to ViolationCodes.INVALID_DURATION,
            )
        }

        test("starts from defaults that connect on start and are critical") {
            val builder = RedisBuilder()
            builder.isConnectedOnStart shouldBe true
            builder.impact = Impact.Degrading
            builder.client { unreachable() }
            val configuration = builder.build()
            configuration.indicator shouldBe RedisBuilder.DEFAULT_INDICATOR
            configuration.drainTimeout shouldBe RedisBuilder.DEFAULT_DRAIN_TIMEOUT
            configuration.toString() shouldBe "RedisConfiguration(indicator=redis, impact=Degrading)"
        }

        test("hands out its description only when it is valid") {
            val configuration = RedisConfiguration(
                client = null,
                isDescribedTwice = false,
                isConnectedOnStart = false,
                drainTimeout = RedisBuilder.DEFAULT_DRAIN_TIMEOUT,
                indicator = RedisBuilder.DEFAULT_INDICATOR,
                impact = Impact.Critical,
            )
            shouldThrow<IllegalStateException> { configuration.description }
        }
    }

    context("a service with a client it does not reach on start") {
        test("starts lazily, contributes its indicator and closes the client when it stops") {
            val client = withTestService(configure = {
                install(Redis) {
                    isConnectedOnStart = false
                    client { unreachable() }
                }
                install(Indicators)
            }) { tested ->
                val contributions = checkNotNull(tested.plugin(Indicators))
                contributions.map { contribution -> contribution.name } shouldBe listOf("redis")
                val client = checkNotNull(tested.plugin(Redis))
                client.state.value shouldBe ClientState.Created
                client
            }
            client.state.value shouldBe ClientState.Closed
        }

        test("fails the start when it cannot reach the server") {
            shouldThrow<IllegalStateException> {
                withTestService(configure = { install(Redis) { client { unreachable() } } }) { }
            }
        }

        test("fails the start when the description of kredis declares its own telemetry") {
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(Redis) {
                        isConnectedOnStart = false
                        client {
                            unreachable()
                            telemetry { isDiagnosticsEnabled = false }
                        }
                    }
                }) { }
            }
        }
    }
})
