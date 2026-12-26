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

package com.davils.kortex.network.client

import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.apiCall
import com.davils.kheck.core.sink.custom.sink
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.network.client.fixture.ECHO_PATH
import com.davils.kortex.network.client.fixture.LOOPBACK
import com.davils.kortex.network.client.fixture.SilentHost
import com.davils.kortex.network.server.fixture.MemorySink
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.seconds

private const val PAYMENTS: String = "payments"
private val patience = 5.seconds

class ClientLogsIntegrationTest : FunSpec({
    context("the log of the clients") {
        test("names the service and the operation of a call that is repeated") {
            val written = MemorySink()
            val gone = SilentHost().use(SilentHost::port)
            val credentials = TestPki.create().meshClient(service = "orders", peer = PAYMENTS)
            withTestService(configure = {
                kaddon {
                    install(Logging) {
                        kheck {
                            level = LogLevel.Debug
                            sink("memory", written)
                        }
                    }
                    install(Clients) {
                        tls = credentials
                        target(PAYMENTS) { mesh(host = LOOPBACK, port = gone) }
                    }
                }
            }) { tested ->
                val api = checkNotNull(tested.addon(Clients)).api(PAYMENTS)
                val call = apiCall(operation = "echo", method = "GET") { path(ECHO_PATH) }
                api.execute(call).shouldBeInstanceOf<Exchange.Failed>()
                eventually(patience) {
                    val repeated = written.records.filter { record -> "A call is repeated" in record }
                    repeated.any { record -> PAYMENTS in record && "echo" in record } shouldBe true
                }
            }
        }
    }
})
