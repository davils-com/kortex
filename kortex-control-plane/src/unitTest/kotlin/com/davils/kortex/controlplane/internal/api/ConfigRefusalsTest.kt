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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAcknowledgement
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val CONFIG: String = "orders-clients"
private const val VERSION: Long = 7L

private fun configsAt(version: Long, service: String = ORDERS): Map<String, ControlPlaneConfig> = mapOf(
    CONFIG to ControlPlaneConfig(
        metadata = ControlPlaneMetadata(name = CONFIG, resourceVersion = version),
        service = service,
        section = "clients",
        patch = emptyMap(),
    ),
)

private fun heardOf(isApplied: Boolean, generation: Long = VERSION): ControlPlaneSignals = ControlPlaneSignals(
    requests = 0L,
    errors = 0L,
    applied = listOf(ControlPlaneAcknowledgement(config = CONFIG, generation = generation, applied = isApplied)),
)

class ConfigRefusalsTest : FunSpec({
    context("a config without a staging that its instances refuse") {
        test("is told once for each of its versions") {
            val events = mutableListOf<ControlPlaneEvent>()
            val refusals = ConfigRefusals { event -> events += event }
            val refused = heardOf(isApplied = false)
            listOf(FIRST, SECOND).forEach { name ->
                refusals.heard(configs = configsAt(VERSION), instance = instanceOf(name), signals = refused)
            }
            events.map(Any::toString) shouldBe listOf("ConfigRefused($CONFIG, $ORDERS/$FIRST)")
            val next = heardOf(isApplied = false, generation = VERSION + 1L)
            refusals.heard(configs = configsAt(VERSION + 1L), instance = instanceOf(SECOND), signals = next)
            events.size shouldBe 2
        }

        test("is told neither when it is applied nor for a config that is gone, changed or of another service") {
            val events = mutableListOf<ControlPlaneEvent>()
            val refusals = ConfigRefusals { event -> events += event }
            val first = instanceOf(FIRST)
            val refused = heardOf(isApplied = false)
            refusals.heard(configs = configsAt(VERSION), instance = first, signals = heardOf(isApplied = true))
            listOf(emptyMap(), configsAt(VERSION + 1L), configsAt(VERSION, service = PAYMENTS)).forEach { configs ->
                refusals.heard(configs = configs, instance = first, signals = refused)
            }
            val silent = ControlPlaneSignals(requests = 0L, errors = 0L)
            refusals.heard(configs = configsAt(VERSION), instance = first, signals = silent)
            events shouldBe emptyList()
        }
    }
})
