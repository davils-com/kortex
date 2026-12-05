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

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.milliseconds

private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"

private val SHORT = 10.milliseconds

class DirtyServicesTest : FunSpec({
    context("the dirty services of the endpoint controller") {
        test("hands out the services marked since the last pass, each once") {
            val dirty = DirtyServices()
            dirty.mark(ORDERS)
            dirty.mark(PAYMENTS)
            dirty.mark(ORDERS)
            dirty.next(SHORT) shouldBe setOf(ORDERS, PAYMENTS)
            dirty.mark(ORDERS)
            dirty.next(SHORT) shouldBe setOf(ORDERS)
        }

        test("asks for a full pass when nothing was marked within the beat") {
            val idle = DirtyServices()
            idle.next(SHORT).shouldBeNull()
        }

        test("asks for a full pass when a change names no service or too many services changed") {
            val unknown = DirtyServices()
            unknown.mark(ORDERS)
            unknown.mark(null)
            unknown.mark(PAYMENTS)
            unknown.next(SHORT).shouldBeNull()
            val crowded = DirtyServices(most = 2)
            listOf("a", "b").forEach(crowded::mark)
            crowded.next(SHORT) shouldBe setOf("a", "b")
            listOf("a", "b", "c").forEach(crowded::mark)
            crowded.next(SHORT).shouldBeNull()
        }
    }
})
