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

private const val PORT: Int = 9443
private const val HOST: String = "10.0.0.1"
private const val PAYMENTS: String = "payments"
private const val ZONE: String = "zone-a"
private const val CELL: String = "cell-a"
private const val REGION: String = "eu"
private const val OTHER_ZONE: String = "zone-b"
private const val OTHER_REGION: String = "us"
private const val OTHER_CELL: String = "cell-b"
private const val OVERPROVISIONING: Double = 1.4
private const val HALF: Double = 0.5
private const val QUARTER: Double = 0.25

private val here: Place = Place(zone = ZONE, cell = CELL, region = REGION)

private fun meshOf(zone: String? = null, cell: String? = null, region: String? = null): Endpoint =
    Endpoint.Mesh(host = HOST, port = Port(PORT), zone = zone, cell = cell, region = region)

class TiersTest : FunSpec({
    context("the tier of an endpoint") {
        test("is its zone, its cell, its region or far, and counts what it does not name as the own one") {
            tierOf(Endpoint.Ipc(IpcAddress.Named(IpcName(PAYMENTS))), here) shouldBe ZONE_TIER
            tierOf(meshOf(zone = ZONE, cell = CELL, region = REGION), here) shouldBe ZONE_TIER
            tierOf(meshOf(zone = OTHER_ZONE, cell = CELL), here) shouldBe CELL_TIER
            tierOf(meshOf(zone = ZONE, cell = OTHER_CELL, region = REGION), here) shouldBe REGION_TIER
            tierOf(meshOf(cell = OTHER_CELL), here) shouldBe REGION_TIER
            tierOf(meshOf(cell = OTHER_CELL, region = OTHER_REGION), here) shouldBe FAR_TIER
            tierOf(meshOf(zone = ZONE), Place(zone = null, cell = null, region = null)) shouldBe CELL_TIER
            tierOf(meshOf(cell = CELL), Place(zone = null, cell = null, region = null)) shouldBe CELL_TIER
            weightOf(Endpoint.Ipc(IpcAddress.Named(IpcName(PAYMENTS)))) shouldBe 1
        }
    }

    context("an endpoint offered again") {
        test("is another one for the balancer once its zone, its cell or its region changed") {
            val held = meshOf(zone = ZONE, cell = CELL, region = REGION)
            val ipc = Endpoint.Ipc(IpcAddress.Named(IpcName(PAYMENTS)))
            isSteeredAlike(one = held, other = meshOf(zone = ZONE, cell = CELL, region = REGION)) shouldBe true
            isSteeredAlike(one = ipc, other = ipc) shouldBe true
            val moved = listOf(
                meshOf(zone = OTHER_ZONE, cell = CELL, region = REGION),
                meshOf(zone = ZONE, cell = OTHER_CELL, region = REGION),
                meshOf(zone = ZONE, cell = CELL, region = OTHER_REGION),
            )
            moved.map { endpoint -> isSteeredAlike(one = endpoint, other = held) }.toSet() shouldBe setOf(false)
        }

        test("is another one for the balancer once its weight changed or it went stale") {
            val port = Port(PORT)
            val held = Endpoint.Mesh(host = HOST, port = port, weight = 1)
            val heavier = Endpoint.Mesh(host = HOST, port = port, weight = 2)
            val stale = Endpoint.Mesh(host = HOST, port = port, weight = 1, isStale = true)
            isSteeredAlike(one = held, other = Endpoint.Mesh(host = HOST, port = port, weight = 1)) shouldBe true
            isSteeredAlike(one = held, other = heavier) shouldBe false
            isSteeredAlike(one = held, other = stale) shouldBe false
        }
    }

    context("the load of the tiers") {
        test("fills the nearest tiers first, by their healthy share stretched by the overprovisioning") {
            shareOf(healthy = 1, total = 2, overprovisioning = OVERPROVISIONING) shouldBe HALF * OVERPROVISIONING
            shareOf(healthy = 2, total = 2, overprovisioning = OVERPROVISIONING) shouldBe 1.0
            shareOf(healthy = 0, total = 0, overprovisioning = OVERPROVISIONING) shouldBe 0.0
            val loads = loadsOf(doubleArrayOf(HALF, 1.0, 1.0))
            loads.toList() shouldBe listOf(HALF, HALF, 0.0)
            tierAt(loads, draw = QUARTER) shouldBe 0
            tierAt(loads, draw = HALF + QUARTER) shouldBe 1
            tierAt(loadsOf(doubleArrayOf(0.0, QUARTER)), draw = HALF) shouldBe 1
            tierAt(loadsOf(doubleArrayOf(0.0, 0.0)), draw = HALF) shouldBe null
            tierAt(loadsOf(doubleArrayOf(QUARTER)), draw = 1.0) shouldBe null
            tierOf(meshOf(region = OTHER_REGION), Place(zone = null, cell = null, region = REGION)) shouldBe CELL_TIER
        }
    }
})
