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

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private const val HOST: String = "10.0.0.7"
private const val OTHER_HOST: String = "10.0.0.8"
private const val PAYMENTS: String = "payments"
private const val PORT: Int = 9443

private val port: Port = Port(PORT)
private val otherPort: Port = Port(PORT + 1)

class EndpointTest : FunSpec({
    context("an endpoint on the mesh") {
        test("equals another of the same host and port") {
            val endpoint = Endpoint.Mesh(HOST, port)
            endpoint shouldBe Endpoint.Mesh(HOST, port)
            endpoint.hashCode() shouldBe Endpoint.Mesh(HOST, port).hashCode()
            endpoint shouldNotBe Endpoint.Mesh(HOST, otherPort)
            endpoint shouldNotBe Endpoint.Mesh(OTHER_HOST, port)
            endpoint.equals(HOST) shouldBe false
            endpoint.toString() shouldBe "Mesh($HOST:$PORT)"
        }

        test("needs a host and a port") {
            shouldThrow<IllegalArgumentException> { Endpoint.Mesh(" ", port) }
            shouldThrow<IllegalArgumentException> { Endpoint.Mesh(HOST, Port.MIN) }
        }

        test("refuses a host that carries more than a host, whoever names it") {
            val refused = listOf("$HOST:46185/ledger/entries/7#", "$HOST/ledger", "user@$HOST", "$HOST?a=b", "$HOST #")
            refused.forEach { host -> shouldThrow<IllegalArgumentException> { Endpoint.Mesh(host, port) } }
        }
    }

    context("an endpoint on IPC") {
        test("equals another of the same address") {
            val address = IpcAddress.Named(IpcName(PAYMENTS))
            val endpoint = Endpoint.Ipc(address)
            endpoint shouldBe Endpoint.Ipc(IpcAddress.Named(IpcName(PAYMENTS)))
            endpoint.hashCode() shouldBe Endpoint.Ipc(address).hashCode()
            endpoint shouldNotBe Endpoint.Ipc(IpcAddress.Named(IpcName("ledger")))
            endpoint.equals(address) shouldBe false
            endpoint.toString() shouldBe "Ipc($address)"
        }
    }

    context("an unreachable service") {
        test("names the service") {
            val failure = UnreachableServiceException(PAYMENTS)
            failure.message shouldBe "No endpoint of payments can take the call"
        }
    }
})
