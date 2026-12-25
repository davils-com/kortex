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

import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteConfigResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetConfigResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListConfigsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutConfigResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchConfigsResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.JsonPrimitive

private const val NAME: String = "orders-clients"
private const val FAILURES: Int = 5

private val config: ControlPlaneConfig = ControlPlaneConfig(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    section = "clients",
    patch = mapOf("ejectionFailures" to JsonPrimitive(FAILURES)),
)

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

class ConfigsApiTest : FunSpec({
    context("the configs") {
        test("are written by an operator, read by every service and refused to be written by a service") {
            withParts { parts, _ ->
                val api = ConfigsApi { parts }
                asOperator { api.putConfig(NAME, config) }.shouldBeInstanceOf<ControlPlanePutConfigResponse.Ok>()
                asOrders { api.putConfig(NAME, config) }.shouldBeInstanceOf<ControlPlanePutConfigResponse.Forbidden>()
                val read = asOrders { api.getConfig(NAME, null) }
                read.shouldBeInstanceOf<ControlPlaneGetConfigResponse.Ok>().body.patch shouldBe config.patch
                asOrders { api.listConfigs(null, null, null) }.shouldBeInstanceOf<ControlPlaneListConfigsResponse.Ok>()
                asOrders { api.watchConfigs(null) }.shouldBeInstanceOf<ControlPlaneWatchConfigsResponse.Ok>()
                asOperator { api.deleteConfig(NAME, null) } shouldBe ControlPlaneDeleteConfigResponse.NoContent
            }
        }

        test("patch each section of a service once") {
            withParts { parts, _ ->
                val api = ConfigsApi { parts }
                asOperator { api.putConfig(NAME, config) }.shouldBeInstanceOf<ControlPlanePutConfigResponse.Ok>()
                val second = config.copy(metadata = ControlPlaneMetadata(name = SECOND))
                asOperator { api.putConfig(SECOND, second) }
                    .shouldBeInstanceOf<ControlPlanePutConfigResponse.Conflict>()
                asOperator { api.putConfig(SECOND, second.copy(section = "server")) }
                    .shouldBeInstanceOf<ControlPlanePutConfigResponse.Ok>()
            }
        }
    }
})
