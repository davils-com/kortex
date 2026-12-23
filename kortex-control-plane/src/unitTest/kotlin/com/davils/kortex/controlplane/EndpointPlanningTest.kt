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
@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Instant

private const val CELL: String = "default"
private const val INDEX_DIGITS: Int = 3

class EndpointPlanningTest : FunSpec({
    context("the plan of the slices of one service") {
        test("packs the ready instances of the service and writes nothing once the slices hold them") {
            val instances = listOf(instanceOf("a"), instanceOf("b"), instanceOf(name = "p", service = PAYMENTS))
            val now = Instant.fromEpochSeconds(1_800_000_000L)
            val planned = plannedSlicesOf(
                cell = CELL,
                region = CELL,
                service = ORDERS,
                instances = instances,
                slices = emptyList(),
                now = now,
            )
            planned.single().endpoints.map { endpoint -> endpoint.instance } shouldBe listOf("a", "b")
            planned.single().origin.cell shouldBe CELL
            val again = plannedSlicesOf(
                cell = CELL,
                region = CELL,
                service = ORDERS,
                instances = instances,
                slices = planned,
                now = now,
            )
            again shouldBe emptyList()
        }

        test("leaves the slices of another service and of another cell alone") {
            val now = Instant.fromEpochSeconds(1_800_000_000L)
            val payments = plannedSlicesOf(
                cell = CELL,
                region = CELL,
                service = PAYMENTS,
                instances = listOf(instanceOf(name = "p", service = PAYMENTS)),
                slices = emptyList(),
                now = now,
            )
            val elsewhere = plannedSlicesOf(
                cell = "other",
                region = CELL,
                service = ORDERS,
                instances = listOf(instanceOf("x")),
                slices = emptyList(),
                now = now,
            )
            val planned = plannedSlicesOf(
                cell = CELL,
                region = CELL,
                service = ORDERS,
                instances = listOf(instanceOf("a")),
                slices = payments + elsewhere,
                now = now,
            )
            val written = planned.single()
            written.service shouldBe ORDERS
            written.endpoints.map { endpoint -> endpoint.instance } shouldBe listOf("a")
        }

        test("keeps the gaps between the slices it holds and fills them first") {
            val now = Instant.fromEpochSeconds(1_800_000_000L)
            val instances = listOf(instanceOf("a"), instanceOf("b"), instanceOf("c"))
            val held = plannedSlicesOf(
                cell = CELL,
                region = CELL,
                service = ORDERS,
                instances = instances.take(1),
                slices = emptyList(),
                now = now,
            )
            val far = held.single().copy(metadata = ControlPlaneMetadata(name = farName(held.single().metadata.name)))
            val planned = plannedSlicesOf(
                cell = CELL,
                region = CELL,
                service = ORDERS,
                instances = instances,
                slices = listOf(far),
                now = now,
            )
            planned.flatMap { slice -> slice.endpoints.map { endpoint -> endpoint.instance } }.toSet() shouldBe
                setOf("a", "b", "c")
        }
    }
})

private fun farName(name: String): String = name.dropLast(INDEX_DIGITS) + "002"
