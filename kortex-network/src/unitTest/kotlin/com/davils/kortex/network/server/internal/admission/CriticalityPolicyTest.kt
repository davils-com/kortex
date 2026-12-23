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

package com.davils.kortex.network.server.internal.admission

import com.davils.kore.core.concurrency.Criticality
import com.davils.kortex.network.server.Exposure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.orNull
import io.kotest.property.checkAll

class CriticalityPolicyTest : FunSpec({
    context("the criticality of a call") {
        test("is the level of its route when the caller names none, and critical for a route without one") {
            effectiveCriticality(route = Criticality.Sheddable, requested = null, exposure = Exposure.Mesh) shouldBe
                Criticality.Sheddable
            effectiveCriticality(route = null, requested = null, exposure = Exposure.Public) shouldBe
                Criticality.Critical
        }

        test("may be lowered by every caller") {
            Exposure.entries.forEach { exposure ->
                effectiveCriticality(
                    route = Criticality.CriticalPlus,
                    requested = Criticality.Sheddable,
                    exposure = exposure,
                ) shouldBe Criticality.Sheddable
            }
        }

        test("may be raised up to critical on the mesh and over IPC, never to critical-plus") {
            listOf(Exposure.Mesh, Exposure.Ipc).forEach { exposure ->
                effectiveCriticality(
                    route = Criticality.Sheddable,
                    requested = Criticality.CriticalPlus,
                    exposure = exposure,
                ) shouldBe Criticality.Critical
            }
        }

        test("is never raised by a public or bootstrap caller") {
            listOf(Exposure.Public, Exposure.Bootstrap).forEach { exposure ->
                effectiveCriticality(
                    route = Criticality.SheddablePlus,
                    requested = Criticality.CriticalPlus,
                    exposure = exposure,
                ) shouldBe Criticality.SheddablePlus
            }
        }

        test("reaches critical-plus only when its route declares it") {
            checkAll(Arb.enum<Criticality>().orNull(), Arb.enum<Exposure>()) { requested, exposure ->
                Criticality.entries.filter { route -> route != Criticality.CriticalPlus }.forEach { route ->
                    val effective = effectiveCriticality(route = route, requested = requested, exposure = exposure)
                    (effective == Criticality.CriticalPlus) shouldBe false
                }
            }
        }
    }
})
