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

import com.davils.kollect.core.health.Impact
import com.davils.konnect.core.port.Port
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.DatabaseState
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import kotlin.time.Duration

private const val LOOPBACK: String = "127.0.0.1"
private const val UNUSED_PORT: Int = 1

internal fun DatabaseBuilder.unreachable() {
    applicationName = "kortex-test"
    endpoint {
        host = LOOPBACK
        port = Port(UNUSED_PORT)
        database = "kortex"
    }
    tls { isDisabled = true }
    isPlaintextPasswordAllowed = true
    credentials("kortex", SecretText.of("kortex-test"))
}

private val Indicators = createPlugin<List<IndicatorContribution>>(name = "indicators") {
    val contributed = collect(HealthIndicators)
    start { contributed.all() }
}

private fun refusalsOf(configure: PostgresBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = PostgresBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class PostgresTest : FunSpec({
    context("the description") {
        test("needs one database, a drain timeout within its range and an indicator kollect accepts") {
            refusalsOf {
                drainTimeout = Duration.ZERO
                indicator = "Bad-Name"
            } shouldContainExactlyInAnyOrder listOf(
                "database" to ViolationCodes.MISSING_DATABASE,
                "drainTimeout" to ViolationCodes.INVALID_DURATION,
                "indicator" to ViolationCodes.INVALID_NAME,
            )
            refusalsOf {
                database { unreachable() }
                database { unreachable() }
                database { unreachable() }
                drainTimeout = PostgresBuilder.MAX_DRAIN_TIMEOUT * 2
            } shouldContainExactlyInAnyOrder listOf(
                "database" to ViolationCode.DUPLICATE,
                "drainTimeout" to ViolationCodes.INVALID_DURATION,
            )
        }

        test("starts from defaults that connect on start and are critical") {
            val builder = PostgresBuilder()
            builder.isConnectedOnStart shouldBe true
            builder.impact = Impact.Degrading
            builder.database { unreachable() }
            val configuration = builder.build()
            configuration.indicator shouldBe PostgresBuilder.DEFAULT_INDICATOR
            configuration.drainTimeout shouldBe PostgresBuilder.DEFAULT_DRAIN_TIMEOUT
            configuration.toString() shouldBe "PostgresConfiguration(indicator=postgres, impact=Degrading)"
        }

        test("hands out its description only when it is valid") {
            val configuration = PostgresConfiguration(
                database = null,
                isDescribedTwice = false,
                isConnectedOnStart = false,
                drainTimeout = PostgresBuilder.DEFAULT_DRAIN_TIMEOUT,
                indicator = PostgresBuilder.DEFAULT_INDICATOR,
                impact = Impact.Critical,
            )
            shouldThrow<IllegalStateException> { configuration.description }
        }
    }

    context("a service with a database it does not reach on start") {
        test("starts lazily, contributes its indicator and closes the database when it stops") {
            val database = withTestService(configure = {
                install(Postgres) {
                    isConnectedOnStart = false
                    database { unreachable() }
                }
                install(Indicators)
            }) { tested ->
                val contributions = checkNotNull(tested.plugin(Indicators))
                contributions.map { contribution -> contribution.name } shouldBe listOf("postgres")
                val database = checkNotNull(tested.plugin(Postgres))
                database.state.value shouldBe DatabaseState.Created
                database
            }
            database.state.value shouldBe DatabaseState.Closed
        }

        test("fails the start when it cannot reach the database") {
            shouldThrow<IllegalStateException> {
                withTestService(configure = { install(Postgres) { database { unreachable() } } }) { }
            }
        }

        test("fails the start when the description of kostgres declares its own telemetry") {
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(Postgres) {
                        isConnectedOnStart = false
                        database {
                            unreachable()
                            telemetry { isDiagnosticsEnabled = false }
                        }
                    }
                }) { }
            }
        }
    }
})
