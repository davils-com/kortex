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

import com.davils.kaddon.core.HostBuilder
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.ktor.client.request.get

private const val PAYMENTS: String = "payments"

private fun HostBuilder.installClients() {
    install(Clients) { discovery = Discovery { emptyList() } }
}

class ServiceClientsTest : FunSpec({
    context("the clients of a service") {
        test("keep one client per service and refuse what is not the name of a service") {
            withTestService(configure = { kaddon { installClients() } }) { tested ->
                val clients = checkNotNull(tested.addon(Clients))
                clients.http(PAYMENTS) shouldBeSameInstanceAs clients.http(PAYMENTS)
                clients.api(PAYMENTS).settings.baseUrl shouldBe "https://payments"
                clients.toString() shouldBe "ServiceClients([payments])"
                clients.configuration.discovery shouldBe clients.configuration.discovery
                shouldThrow<IllegalArgumentException> { clients.http("Payments") }
                shouldThrow<IllegalArgumentException> { clients.api("") }
            }
        }

        test("fail a call that finds no endpoint") {
            withTestService(configure = { kaddon { installClients() } }) { tested ->
                val clients = checkNotNull(tested.addon(Clients))
                val client = clients.http(PAYMENTS)
                val failure = shouldThrow<UnreachableServiceException> { client.get("https://payments/") }
                failure.message shouldBe "No endpoint of payments can take the call"
            }
        }

        test("are closed by the shutdown of the service") {
            val clients = withTestService(configure = {
                kaddon {
                    install(Clients) { discovery = Discovery { emptyList() } }
                }
            }) { tested ->
                val started = checkNotNull(tested.addon(Clients))
                started.http(PAYMENTS)
                started
            }
            shouldThrow<IllegalStateException> { clients.http(PAYMENTS) }
            clients.close()
        }
    }
})
