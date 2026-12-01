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

import com.davils.kollect.core.health.HealthStatus
import com.davils.kortex.core.health.HealthIndicators
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.fixture.server.Docker
import com.davils.kortex.fixture.server.RedisServer
import com.davils.kortex.testing.withTestService
import com.davils.kredis.core.ClientState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val Indicators = createPlugin<List<IndicatorContribution>>(name = "indicators") {
    val contributed = collect(HealthIndicators)
    start { contributed.all() }
}

class RedisIntegrationTest : FunSpec({
    context("a service with Redis").config(enabledIf = { Docker.isAvailable }) {
        test("reaches the server on start, reports it healthy and closes the client when it stops") {
            val server = RedisServer.shared
            val client = withTestService(configure = {
                install(Indicators)
                install(Redis) {
                    client {
                        endpoint {
                            host = server.host
                            port = server.port
                        }
                        tls { isDisabled = true }
                    }
                }
            }) { tested ->
                val client = checkNotNull(tested.plugin(Redis))
                client.state.value shouldBe ClientState.Ready
                client.check().status shouldBe HealthStatus.Up
                val contributed = checkNotNull(tested.plugin(Indicators)).single()
                contributed.indicator.check().status shouldBe HealthStatus.Up
                client
            }
            client.state.value shouldBe ClientState.Closed
        }
    }
})
