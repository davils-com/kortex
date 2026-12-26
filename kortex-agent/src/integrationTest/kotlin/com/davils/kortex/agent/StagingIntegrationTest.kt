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

import com.davils.kortex.agent.fixture.CONTROL_PLANE
import com.davils.kortex.agent.fixture.OPERATOR
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.network.api.controlplane.client.ControlPlaneConfigsClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStaging
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetConfigResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutConfigResult
import com.davils.kortex.network.client.Clients
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 120_000L
private const val ORDERS: String = "orders"
private const val NAME: String = "orders-clients"
private const val HALF: Int = 5_000

private val patience = 30.seconds
private val poll = 50.milliseconds

private fun configOf(failures: Int, metadata: ControlPlaneMetadata = ControlPlaneMetadata(name = NAME)) =
    ControlPlaneConfig(
        metadata = metadata,
        service = ORDERS,
        section = "clients",
        patch = mapOf("ejectionFailures" to JsonPrimitive(failures)),
        staged = ControlPlaneStaging(steps = listOf(HALF), intervalSeconds = 1),
    )

private suspend fun ControlPlaneConfigsClient.ended(): ControlPlaneConfig = withTimeout(patience) {
    var config = getConfig(NAME).shouldBeInstanceOf<ControlPlaneGetConfigResult.Ok>().body
    while (config.status?.phase == ControlPlaneStagingStatusPhase.PROGRESSING) {
        delay(poll)
        config = getConfig(NAME).shouldBeInstanceOf<ControlPlaneGetConfigResult.Ok>().body
    }
    config
}

class StagingIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a staged config of a service in the mesh") {
        test("is promoted once every instance applied it, and falls back when the section refuses it") {
            val root = Root.create()
            root.withControlPlane(validity = 1.minutes) { node ->
                root.withMember(ORDERS, node) { _ ->
                    root.withMember(ORDERS, node) { _ ->
                        root.withMember(OPERATOR, node) { operator ->
                            val clients = checkNotNull(operator.addon(Clients))
                            val configs = ControlPlaneConfigsClient(clients.api(CONTROL_PLANE))
                            configs
                                .putConfig(NAME, configOf(failures = 3))
                                .shouldBeInstanceOf<ControlPlanePutConfigResult.Ok>()
                            val promoted = configs.ended()
                            promoted.status?.phase shouldBe ControlPlaneStagingStatusPhase.PROMOTED
                            configs
                                .putConfig(NAME, configOf(failures = -1, metadata = promoted.metadata))
                                .shouldBeInstanceOf<ControlPlanePutConfigResult.Ok>()
                            val fallen = configs.ended()
                            fallen.status?.phase shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
                            fallen.status?.stable shouldBe promoted.patch
                            configs
                                .putConfig(NAME, configOf(failures = 5, metadata = fallen.metadata))
                                .shouldBeInstanceOf<ControlPlanePutConfigResult.Ok>()
                            configs.ended().status?.phase shouldBe ControlPlaneStagingStatusPhase.PROMOTED
                        }
                    }
                }
            }
        }
    }
})
