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

import com.davils.kortex.controlplane.ControlPlaneEvent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe

private const val WORK: String = "failing"
private const val TOLD: String = "LeaderWorkFailed(failing)"

private suspend fun Faults.failing(): Boolean = contained(WORK) { error("The analysis of a rollout broke") }

class FaultsTest : FunSpec({
    context("a piece of work that fails") {
        test("is told once until it works again") {
            val events = mutableListOf<ControlPlaneEvent>()
            val faults = Faults(events::add)
            List(2) { faults.failing() } shouldContainExactly listOf(false, false)
            events.map { event -> event.toString() } shouldContainExactly listOf(TOLD)
            faults.contained(WORK) { } shouldBe true
            faults.failing() shouldBe false
            events.map { event -> event.toString() } shouldContainExactly listOf(TOLD, TOLD)
        }

        test("is told again by the next leader") {
            val events = mutableListOf<ControlPlaneEvent>()
            val faults = Faults(events::add)
            faults.failing() shouldBe false
            faults.forgotten()
            faults.failing() shouldBe false
            events.map { event -> event.toString() } shouldContainExactly listOf(TOLD, TOLD)
        }
    }
})
