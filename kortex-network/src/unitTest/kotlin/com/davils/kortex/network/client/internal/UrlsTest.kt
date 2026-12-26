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

package com.davils.kortex.network.client.internal

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.network.client.Endpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.http.Url

private val mesh: Endpoint = Endpoint.Mesh("10.0.0.7", Port(9443))
private val local: Endpoint = Endpoint.Ipc(IpcAddress.Named(IpcName("payments")))

private const val ORDERS_OVER_IPC: String = "http://payments/orders"

private fun towardOf(url: String, endpoint: Endpoint): String {
    val rewritten = Url(url).toward(endpoint)
    return rewritten.toString()
}

class UrlsTest : FunSpec({
    context("the URL of a call") {
        test("names the instance on the mesh with TLS and keeps the path and the query") {
            towardOf("https://payments/orders?page=2", mesh) shouldBe "https://10.0.0.7:9443/orders?page=2"
            towardOf(ORDERS_OVER_IPC, mesh) shouldBe "https://10.0.0.7:9443/orders"
        }

        test("puts an IPv6 address into brackets, however the endpoint names it") {
            listOf("fd00::7", "[fd00::7]", "fd00:0:0:0:0:0:0:7", "FD00::7").forEach { host ->
                val endpoint = Endpoint.Mesh(host, Port(9443))
                towardOf("https://payments/orders?page=2", endpoint) shouldBe "https://[fd00::7]:9443/orders?page=2"
            }
        }

        test("keeps a socket of the web secure on the mesh") {
            towardOf("ws://payments/stream", mesh) shouldBe "wss://10.0.0.7:9443/stream"
        }

        test("keeps the name of the service as its host over IPC") {
            towardOf("https://payments/orders", local) shouldBe ORDERS_OVER_IPC
            towardOf("https://payments:8443/orders", local) shouldBe ORDERS_OVER_IPC
        }
    }
})
