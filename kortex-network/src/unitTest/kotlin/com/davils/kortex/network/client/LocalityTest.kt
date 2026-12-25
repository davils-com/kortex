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
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldStartWith
import kotlinx.serialization.json.Json

private const val PORT: Int = 9443
private const val HOST: String = "10.0.0.1"
private const val BELOW_ZERO: Double = -0.1
private const val STRETCH: Double = 1.2
private const val PANIC: Double = 0.3
private const val ZONE_ENDPOINTS: Int = 3

class LocalityTest : FunSpec({
    context("the locality of the clients") {
        test("starts at its defaults and compares by its settings") {
            val built = LocalityBuilder().build()
            built shouldBe Locality.DEFAULT
            built.hashCode() shouldBe Locality.DEFAULT.hashCode()
            (built == Any()) shouldBe false
            built.toString() shouldStartWith "Locality(Prefer"
            built.overprovisioning shouldBe LocalityBuilder.DEFAULT_OVERPROVISIONING
        }

        test("refuses every setting out of its bounds, at the bounds and past them") {
            val accepted = LocalityBuilder()
            accepted.overprovisioning = LocalityBuilder.MAX_OVERPROVISIONING
            accepted.panicThreshold = 1.0
            accepted.minZoneEndpoints = LocalityBuilder.MAX_ZONE_ENDPOINTS
            accepted.validate().errors shouldBe emptyList()
            val refused = LocalityBuilder()
            refused.overprovisioning = LocalityBuilder.MAX_OVERPROVISIONING + 1.0
            refused.panicThreshold = BELOW_ZERO
            refused.minZoneEndpoints = LocalityBuilder.MAX_ZONE_ENDPOINTS + 1
            val paths = refused.validate().errors.map { violation -> violation.path.toString() }
            paths shouldBe listOf("overprovisioning", "panicThreshold", "minZoneEndpoints")
            val clients = ClientsBuilder()
            clients.locality { isCrossRegion = true }
            clients.discovery = Discovery { emptyList() }
            clients.build().locality.isCrossRegion shouldBe true
        }
    }

    context("an endpoint on the mesh") {
        test("takes a weight from 1 to the most and nothing else") {
            Endpoint.Mesh(host = HOST, port = Port(PORT), weight = Endpoint.Mesh.MAX_WEIGHT).weight shouldBe
                Endpoint.Mesh.MAX_WEIGHT
            shouldThrow<IllegalArgumentException> { Endpoint.Mesh(host = HOST, port = Port(PORT), weight = 0) }
            shouldThrow<IllegalArgumentException> {
                Endpoint.Mesh(host = HOST, port = Port(PORT), weight = Endpoint.Mesh.MAX_WEIGHT + 1)
            }
        }
    }

    context("a discovery") {
        test("names no zone, cell or region unless it knows them") {
            val discovery = Discovery { emptyList() }
            discovery.zone shouldBe null
            discovery.cell shouldBe null
            discovery.region shouldBe null
        }
    }

    context("the locality in a document") {
        test("writes what it names and reads back the same") {
            val full = ClientsLocality(
                mode = LocalityMode.Off,
                overprovisioning = STRETCH,
                panicThreshold = PANIC,
                minZoneEndpoints = ZONE_ENDPOINTS,
                isCrossRegion = true,
            )
            val text = Json.encodeToString(ClientsLocality.serializer(), full)
            val read = Json.decodeFromString(ClientsLocality.serializer(), text)
            read shouldBe full
            read.hashCode() shouldBe full.hashCode()
            Json.encodeToString(ClientsLocality.serializer(), ClientsLocality()) shouldBe "{}"
            val everything = Json { encodeDefaults = true }
            val written = everything.encodeToString(ClientsLocality.serializer(), ClientsLocality())
            everything.decodeFromString(ClientsLocality.serializer(), written) shouldBe ClientsLocality()
            val low = LocalityBuilder()
            low.overprovisioning = PANIC
            low.panicThreshold = STRETCH + 1.0
            low.minZoneEndpoints = 0
            low.validate().errors.size shouldBe ZONE_ENDPOINTS
        }
    }
})
