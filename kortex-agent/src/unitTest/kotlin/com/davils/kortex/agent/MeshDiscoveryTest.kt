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

package com.davils.kortex.agent

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.agent.internal.CellDestinations
import com.davils.kortex.agent.internal.Destinations
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLocality
import com.davils.kortex.network.client.Endpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val PORT: Int = 9_443
private const val HOST: String = "10.0.0.1"
private const val PAYMENTS: String = "payments"
private const val ZONE: String = "zone-a"
private const val FORMER: String = "default"
private const val RENAMED: String = "eu-1"
private const val REGION: String = "eu"
private const val PEER: String = "cell-b"

private val local: Endpoint = Endpoint.Ipc(IpcAddress.Named(IpcName(PAYMENTS)))

private fun meshIn(cell: String, host: String = HOST): Endpoint =
    Endpoint.Mesh(host = host, port = Port(PORT), zone = ZONE, cell = cell, region = cell, weight = 2, isStale = true)

private fun MeshDiscovery.knows(vararg endpoints: Endpoint) {
    val cells = listOf(CellDestinations(all = endpoints.toList()))
    replace(mapOf(PAYMENTS to Destinations(cells)))
}

private suspend fun MeshDiscovery.places(): List<Pair<String?, String?>> {
    val found = endpoints(PAYMENTS)
    return found.filterIsInstance<Endpoint.Mesh>().map { mesh -> mesh.cell to mesh.region }
}

class MeshDiscoveryTest : FunSpec({
    context("an agent whose control plane comes back with another cell") {
        test("counts the endpoints of its former cell as those of the new one until they are gone") {
            val discovery = MeshDiscovery()
            discovery.place(ControlPlaneLocality(cell = FORMER, region = FORMER, zone = ZONE))
            discovery.knows(meshIn(FORMER), meshIn(PEER, host = "10.0.0.2"), local)
            discovery.places() shouldBe listOf(FORMER to FORMER, PEER to PEER)
            discovery.place(ControlPlaneLocality(cell = RENAMED, region = REGION))
            discovery.zone shouldBe ZONE
            discovery.places() shouldBe listOf(RENAMED to REGION, PEER to PEER)
            val moved = discovery.endpoints(PAYMENTS).first() as Endpoint.Mesh
            listOf(moved.zone, moved.weight, moved.isStale) shouldBe listOf(ZONE, 2, true)
            discovery.endpoints(PAYMENTS).last() shouldBe local
            discovery.place(ControlPlaneLocality(cell = RENAMED, region = REGION))
            discovery.place(null)
            discovery.knows(meshIn(FORMER), meshIn(RENAMED))
            discovery.places() shouldBe listOf(RENAMED to REGION)
        }

        test("takes the former name for that of another cell once none of its own endpoints has it") {
            val discovery = MeshDiscovery()
            discovery.place(ControlPlaneLocality(cell = FORMER, region = FORMER))
            discovery.place(ControlPlaneLocality(cell = RENAMED, region = REGION))
            discovery.knows(meshIn(RENAMED))
            discovery.knows(meshIn(RENAMED), meshIn(FORMER, host = "10.0.0.2"))
            discovery.places() shouldBe listOf(RENAMED to RENAMED, FORMER to FORMER)
        }
    }
})
