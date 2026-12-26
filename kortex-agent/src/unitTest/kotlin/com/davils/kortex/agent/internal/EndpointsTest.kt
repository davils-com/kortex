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
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLocality
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMeshEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import com.davils.kortex.network.client.Endpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf

private const val NODE: String = "node-a"
private const val PORT: Int = 8444
private const val ADDRESS: String = "10.0.0.1"
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val NAMED: String = "user:orders"
private const val WEIGHT: Int = 3
private const val CELL: String = "cell-a"
private const val ZONE: String = "zone-a"
private const val REGION: String = "eu"

private val reachable: ControlPlaneMeshEndpoint = ControlPlaneMeshEndpoint(ADDRESS, PORT)
private val meshed: Endpoint = Endpoint.Mesh(ADDRESS, Port(PORT))

private val taking: ControlPlaneConditions = ControlPlaneConditions(serving = true, stale = false)
private val lost: ControlPlaneConditions = ControlPlaneConditions(serving = false, stale = true, staleSince = 1L)
private val origin: ControlPlaneOrigin = ControlPlaneOrigin(cell = "default", region = "default")

private fun endpoint(
    host: String?,
    ipc: String?,
    mesh: ControlPlaneMeshEndpoint? = reachable,
    conditions: ControlPlaneConditions = taking,
): ControlPlaneSliceEndpoint =
    ControlPlaneSliceEndpoint(instance = "i1", mesh = mesh, ipc = ipc, host = host, conditions = conditions)

private fun sliceOf(
    name: String,
    service: String,
    vararg endpoints: ControlPlaneSliceEndpoint,
): ControlPlaneEndpointSlice = ControlPlaneEndpointSlice(
    metadata = ControlPlaneMetadata(name),
    service = service,
    origin = origin,
    endpoints = endpoints.toList(),
)

private fun lostAt(mesh: ControlPlaneMeshEndpoint): ControlPlaneSliceEndpoint =
    endpoint(host = null, ipc = null, mesh = mesh, conditions = lost)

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
            val elsewhere = ControlPlaneMeshEndpoint("$ADDRESS:46185/entries/7#", PORT)
            endpointOf(endpoint(host = null, ipc = null, mesh = elsewhere), NODE) shouldBe null
        }

        test("is reached over IPC only within the own cell, as far as the cells are known") {
            val near = endpoint(host = NODE, ipc = NAMED)
            val local = Endpoint.Ipc(IpcAddress.Named(IpcName(ORDERS)))
            endpointOf(endpoint = near, hostId = NODE, cell = CELL) shouldBe local
            endpointOf(endpoint = near, hostId = NODE, origin = origin) shouldBe local
            endpointOf(endpoint = near, hostId = NODE, origin = origin, cell = origin.cell) shouldBe local
            val foreign = endpointOf(endpoint = near, hostId = NODE, origin = origin, cell = CELL)
            foreign.shouldBeInstanceOf<Endpoint.Mesh>().cell shouldBe origin.cell
        }

        test("fill the discovery, which forgets the services without endpoints") {
            val slices = mapOf(
                ORDERS to sliceOf(name = ORDERS, service = ORDERS, endpoint(null, null)),
                PAYMENTS to sliceOf(name = PAYMENTS, service = PAYMENTS),
            )
            val discovery = MeshDiscovery()
            discovery.endpoints(ORDERS) shouldBe emptyList()
            discovery.replace(endpointsOf(slices, NODE))
            discovery.services shouldBe setOf(ORDERS)
            discovery.endpoints(ORDERS) shouldBe listOf(meshed)
            discovery.endpoints(PAYMENTS) shouldBe emptyList()
            discovery.toString() shouldContain ORDERS
        }

        test("merge the slices of a service and use lost instances only when no other is left") {
            val other = ControlPlaneMeshEndpoint("10.0.0.2", PORT)
            val slices = mapOf(
                "orders-a" to sliceOf(name = "orders-a", service = ORDERS, endpoint(null, null)),
                "orders-b" to sliceOf(name = "orders-b", service = ORDERS, lostAt(other)),
                PAYMENTS to sliceOf(name = PAYMENTS, service = PAYMENTS, lostAt(other)),
            )
            val found = endpointsOf(slices, NODE)
            found[ORDERS]?.all shouldBe listOf(meshed)
            found[PAYMENTS]?.all shouldBe listOf(Endpoint.Mesh("10.0.0.2", Port(PORT)))
        }

        test("carry the cell and region of their slice and their weight, and learn the place of the caller") {
            val weighty = endpoint(host = null, ipc = null).copy(weight = WEIGHT)
            val found = endpointsOf(mapOf(ORDERS to sliceOf(name = ORDERS, service = ORDERS, weighty)), NODE)
            val mesh = found.getValue(ORDERS).all.single() as Endpoint.Mesh
            mesh.cell shouldBe origin.cell
            mesh.region shouldBe origin.region
            mesh.weight shouldBe WEIGHT
            val discovery = MeshDiscovery()
            discovery.locate(ZONE)
            discovery.place(null)
            discovery.cell shouldBe null
            discovery.place(ControlPlaneLocality(cell = CELL, region = REGION))
            discovery.zone shouldBe ZONE
            discovery.cell shouldBe CELL
            discovery.region shouldBe REGION
            discovery.place(ControlPlaneLocality(cell = CELL, region = REGION, zone = "zone-b"))
            discovery.zone shouldBe "zone-b"
        }
    }
})
