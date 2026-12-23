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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val PER_SLICE: Int = 2
private const val MAX_SLICES: Int = 3
private const val LONGEST_NAME: Int = 63
private const val INDEX: Int = 7
private const val CELL: String = "default"
private const val OTHER_CELL: String = "other"
private const val ORDERS: String = "orders"

private val taking: ControlPlaneConditions = ControlPlaneConditions(serving = true, stale = false)

private fun endpointsOf(names: List<String>): List<ControlPlaneSliceEndpoint> =
    names.map { name -> ControlPlaneSliceEndpoint(instance = name, conditions = taking) }

private fun packedOf(previous: List<List<String>>, names: List<String>): Packed =
    Slicing.pack(previous = previous, desired = endpointsOf(names), perSlice = PER_SLICE, maxSlices = MAX_SLICES)

private fun namesOf(slices: List<List<ControlPlaneSliceEndpoint>>): List<List<String>> =
    slices.map { slice -> slice.map { endpoint -> endpoint.instance } }

class SlicingTest : FunSpec({
    context("the name of a slice") {
        test("joins the service, a digest of its cell and service and its index, and reads the index back") {
            val name = Slicing.nameOf(cell = CELL, service = ORDERS, index = INDEX)
            name.startsWith("$ORDERS-") shouldBe true
            name.endsWith("-007") shouldBe true
            Slicing.indexOf(name) shouldBe INDEX
            Slicing.indexOf(ORDERS) shouldBe null
            val other = Slicing.nameOf(cell = OTHER_CELL, service = ORDERS, index = INDEX)
            other shouldBe Slicing.nameOf(cell = OTHER_CELL, service = ORDERS, index = INDEX)
            (other == name) shouldBe false
        }

        test("is a label of the domain name system for every service") {
            val services = Arb.string(minSize = 1, maxSize = LONGEST_NAME)
            checkAll(services, Arb.int(0..Slicing.MAX_SLICES)) { service, index ->
                val name = Slicing.nameOf(cell = CELL, service = service, index = index)
                (name.length <= LONGEST_NAME) shouldBe true
            }
        }
    }

    context("the packing of endpoints") {
        test("keeps an endpoint in its slice and fills the gaps first") {
            val previous = listOf(listOf("a", "b"), listOf("c"))
            val packed = packedOf(previous, listOf("a", "c", "d", "e"))
            namesOf(packed.slices) shouldBe listOf(listOf("a", "d"), listOf("c", "e"))
            packed.overflow shouldBe 0
        }

        test("packs anew when fewer than half of the places are used") {
            val previous = listOf(listOf("a", "b"), listOf("c", "d"), listOf("e"))
            val packed = packedOf(previous, listOf("e", "a"))
            namesOf(packed.slices) shouldBe listOf(listOf("a", "e"))
        }

        test("keeps the slices while half of the places are used") {
            val previous = listOf(listOf("a", "b"), listOf("c", "d"))
            val packed = packedOf(previous, listOf("a", "c"))
            namesOf(packed.slices) shouldBe listOf(listOf("a"), listOf("c"))
        }

        test("counts what does not fit into the most slices of a service") {
            val names = List(PER_SLICE * MAX_SLICES + 1) { index -> "i$index" }
            val packed = packedOf(emptyList(), names)
            packed.slices.size shouldBe MAX_SLICES
            packed.overflow shouldBe 1
        }

        test("places every endpoint once while it fits") {
            checkAll(Arb.list(Arb.int(0..PER_SLICE * MAX_SLICES), 0..PER_SLICE * MAX_SLICES)) { indices ->
                val names = indices.distinct().map { index -> "i$index" }
                val placed = namesOf(packedOf(emptyList(), names).slices).flatten()
                placed.sorted() shouldBe names.sorted()
            }
        }
    }
})
