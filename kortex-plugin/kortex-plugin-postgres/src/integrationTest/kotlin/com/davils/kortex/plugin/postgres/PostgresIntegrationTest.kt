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

import com.davils.kollect.core.health.HealthStatus
import com.davils.konnect.core.port.Port
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.fixture.server.Docker
import com.davils.kortex.fixture.server.PostgresServer
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.DatabaseBuilder
import com.davils.kostgres.core.DatabaseState
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun DatabaseBuilder.reachable(server: PostgresServer, password: String = PostgresServer.PASSWORD) {
    applicationName = "kortex-integration"
    endpoint {
        host = server.host
        port = Port(server.port)
        database = PostgresServer.DATABASE
    }
    tls { isDisabled = true }
    isPlaintextPasswordAllowed = true
    credentials(PostgresServer.USER, SecretText.of(password))
}

private val Indicators = createPlugin<List<IndicatorContribution>>(name = "indicators") {
    val contributed = collect(HealthIndicators)
    start { contributed.all() }
}

class PostgresIntegrationTest : FunSpec({
    context("a service with Postgres").config(enabledIf = { Docker.isAvailable }) {
        test("reaches the database on start, reports it healthy and closes it when it stops") {
            val server = PostgresServer.shared
            val database = withTestService(configure = {
                install(Postgres) { database { reachable(server) } }
                install(Indicators)
            }) { tested ->
                val database = checkNotNull(tested.plugin(Postgres))
                database.state.value shouldBe DatabaseState.Ready
                database.check().status shouldBe HealthStatus.Up
                val contributed = checkNotNull(tested.plugin(Indicators)).single()
                contributed.indicator.check().status shouldBe HealthStatus.Up
                database
            }
            database.state.value shouldBe DatabaseState.Closed
        }

        test("fails the start when the database refuses the credentials") {
            val server = PostgresServer.shared
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(Postgres) {
                        database { reachable(server, password = PostgresServer.PASSWORD.reversed()) }
                    }
                }) { }
            }
        }
    }
})
