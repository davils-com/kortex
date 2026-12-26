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

import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val SERVICE: String = "orders"
private const val SECTION: String = "clients"
private const val REVISION: Long = 7L
private const val FAILURES: Int = 5
private const val EJECTION: String = "ejectionFailures"
private const val ACKNOWLEDGED: Int = 64
private const val FIRST_CONFIG: String = "a-clients"
private const val OTHER_SERVICE: String = "payments"

private fun configOf(name: String, service: String = SERVICE, section: String = SECTION): ControlPlaneConfig =
    ControlPlaneConfig(
        metadata = ControlPlaneMetadata(name = name, resourceVersion = REVISION),
        service = service,
        section = section,
        patch = mapOf(EJECTION to JsonPrimitive(FAILURES)),
    )

class ConfigTuningTest : FunSpec({
    context("the patches of the configs of a service") {
        test("are those of its own service and section, the first by name, and none before any is known") {
            val tuning = ConfigTuning(SERVICE)
            val none = tuning.patchesOf(SECTION)
            none.first().shouldBeNull()
            val configs = listOf(
                configOf("b-clients"),
                configOf(FIRST_CONFIG),
                configOf(OTHER_SERVICE, service = OTHER_SERVICE),
                configOf("server", section = "server"),
            )
            tuning.update(configs.associateBy { config -> config.metadata.name })
            val patch = checkNotNull(tuning.patchesOf(SECTION).first())
            patch.source shouldBe FIRST_CONFIG
            patch.revision shouldBe REVISION
            patch.patch[EJECTION] shouldBe JsonPrimitive(FAILURES)
            val other = tuning.patchesOf("logging")
            other.first().shouldBeNull()
        }

        test("follow the stage of a staged config and remember what the sections acknowledged") {
            val instance = "instance-1"
            val tuning = ConfigTuning(service = SERVICE, instance = instance)
            val stable = mapOf(EJECTION to JsonPrimitive(3))
            val status = ControlPlaneStagingStatus(
                phase = ControlPlaneStagingStatusPhase.PROGRESSING,
                generation = 2L,
                step = 0,
                basisPoints = 0,
                stable = stable,
            )
            val staged = configOf(FIRST_CONFIG).copy(status = status)
            patchFor(staged, instance) shouldBe stable
            patchFor(staged.copy(status = status.copy(canary = instance)), instance) shouldBe staged.patch
            patchFor(staged.copy(status = status.copy(basisPoints = 10_000)), instance) shouldBe staged.patch
            val promoted = status.copy(phase = ControlPlaneStagingStatusPhase.PROMOTED)
            patchFor(staged.copy(status = promoted), instance) shouldBe staged.patch
            val rolledBack = status.copy(phase = ControlPlaneStagingStatusPhase.ROLLED_BACK, stable = null)
            patchFor(staged.copy(status = rolledBack), instance).shouldBeNull()
            patchFor(staged.copy(status = status.copy(basisPoints = null)), instance) shouldBe staged.patch
            val unversioned = staged.copy(metadata = ControlPlaneMetadata(name = FIRST_CONFIG), status = null)
            tuning.update(mapOf(FIRST_CONFIG to unversioned))
            checkNotNull(tuning.patchesOf(SECTION).first()).revision shouldBe 0L
            tuning.update(mapOf(FIRST_CONFIG to staged))
            val held = checkNotNull(tuning.patchesOf(SECTION).first())
            held.patch shouldBe JsonObject(stable)
            tuning.acknowledge(section = SECTION, patch = held, isApplied = false)
            tuning.acknowledgements() shouldBe emptyList()
            tuning.update(mapOf(FIRST_CONFIG to staged.copy(status = status.copy(canary = instance))))
            val patch = checkNotNull(tuning.patchesOf(SECTION).first())
            patch.revision shouldBe 2L
            tuning.acknowledge(section = SECTION, patch = patch, isApplied = false)
            tuning.acknowledge(section = SECTION, patch = patch, isApplied = true)
            repeat(ACKNOWLEDGED) { index ->
                val other = RemotePatch(patch = JsonObject(emptyMap()), source = "config-$index", revision = 1L)
                tuning.acknowledge(section = SECTION, patch = other, isApplied = true)
            }
            val acknowledgements = tuning.acknowledgements()
            acknowledgements.size shouldBe ACKNOWLEDGED
            acknowledgements.none { found -> found.config == FIRST_CONFIG } shouldBe true
            tuning.update(mapOf(FIRST_CONFIG to staged.copy(status = rolledBack)))
            val after = tuning.patchesOf(SECTION)
            after.first().shouldBeNull()
        }
    }
})
