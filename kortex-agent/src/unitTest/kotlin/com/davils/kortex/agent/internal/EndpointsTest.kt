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

package com.davils.kortex.agent.internal

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.konnect.ipc.core.address.IpcScope
import com.davils.kortex.agent.MeshDiscovery
import com.davils.kortex.client.Endpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneMeshEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain

private const val NODE: String = "node-a"
private const val PORT: Int = 8444
private const val ADDRESS: String = "10.0.0.1"
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val NAMED: String = "user:orders"

private val reachable: ControlPlaneMeshEndpoint = ControlPlaneMeshEndpoint(ADDRESS, PORT)
private val meshed: Endpoint = Endpoint.Mesh(ADDRESS, Port(PORT))

private fun endpoint(host: String?, ipc: String?, mesh: ControlPlaneMeshEndpoint? = reachable): ControlPlaneEndpoint =
    ControlPlaneEndpoint(instance = "i1", mesh = mesh, ipc = ipc, host = host)

class EndpointsTest : FunSpec({
    context("an IPC address in its text form") {
        test("is read back for the named addresses and the pipes, and for nothing else") {
            ipcAddressOf(NAMED) shouldBe IpcAddress.Named(IpcName(ORDERS), IpcScope.User)
            ipcAddressOf("system:orders") shouldBe IpcAddress.Named(IpcName(ORDERS), IpcScope.System)
            ipcAddressOf("pipe:orders") shouldBe IpcAddress.WindowsPipe(ORDERS)
            ipcAddressOf("unix:/run/orders.sock") shouldBe null
            ipcAddressOf("user:Not Valid") shouldBe null
            ipcAddressOf("pipe:") shouldBe null
            ipcAddressOf(ORDERS) shouldBe null
            ipcAddressOf("tcp:orders") shouldBe null
        }
    }

    context("an endpoint of a slice") {
        test("is reached over IPC on the same host, on the mesh otherwise, and left out without either") {
            val local = Endpoint.Ipc(IpcAddress.Named(IpcName(ORDERS)))
            endpointOf(endpoint(host = NODE, ipc = NAMED), NODE) shouldBe local
            endpointOf(endpoint(host = "node-b", ipc = NAMED), NODE) shouldBe meshed
            endpointOf(endpoint(host = NODE, ipc = NAMED), null) shouldBe meshed
            endpointOf(endpoint(host = NODE, ipc = null), NODE) shouldBe meshed
            endpointOf(endpoint(host = NODE, ipc = "broken"), NODE) shouldBe meshed
            endpointOf(endpoint(host = null, ipc = null, mesh = null), NODE) shouldBe null
            val blank = endpoint(host = null, ipc = null, mesh = ControlPlaneMeshEndpoint(" ", PORT))
            endpointOf(blank, NODE) shouldBe null
        }

        test("fill the discovery, which forgets the services without endpoints") {
            val slices = mapOf(
                ORDERS to ControlPlaneEndpointSlice(ControlPlaneMetadata(ORDERS), listOf(endpoint(null, null))),
                PAYMENTS to ControlPlaneEndpointSlice(ControlPlaneMetadata(PAYMENTS), emptyList()),
            )
            val discovery = MeshDiscovery()
            discovery.endpoints(ORDERS) shouldBe emptyList()
            discovery.replace(endpointsOf(slices, NODE))
            discovery.services shouldBe setOf(ORDERS)
            discovery.endpoints(ORDERS) shouldBe listOf(meshed)
            discovery.endpoints(PAYMENTS) shouldBe emptyList()
            discovery.toString() shouldContain ORDERS
        }
    }
})
