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
import com.davils.kore.core.validation.validate
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlag
import com.davils.kortex.network.api.controlplane.model.ControlPlaneFlagRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListFlagsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutFlagResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchFlagsResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val NAME: String = "orders-checkout"
private const val SHARE: Int = 5
private const val LONGEST_VERSION: Int = 128

private val config: ControlPlaneFlag = ControlPlaneFlag(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    flag = "new-checkout",
    rules = listOf(ControlPlaneFlagRule(value = "true", basisPoints = SHARE)),
)

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

class FlagsApiTest : FunSpec({
    context("the configs") {
        test("are written by an operator, read by every service and refused to be written by a service") {
            withParts { parts, _ ->
                val api = FlagsApi { parts }
                asOperator { api.putFlag(NAME, config) }.shouldBeInstanceOf<ControlPlanePutFlagResponse.Ok>()
                asOrders { api.putFlag(NAME, config) }.shouldBeInstanceOf<ControlPlanePutFlagResponse.Forbidden>()
                val read = asOrders { api.getFlag(NAME, null) }
                read.shouldBeInstanceOf<ControlPlaneGetFlagResponse.Ok>().body.rules shouldBe config.rules
                asOrders { api.listFlags(null, null, null) }.shouldBeInstanceOf<ControlPlaneListFlagsResponse.Ok>()
                asOrders { api.watchFlags(null) }.shouldBeInstanceOf<ControlPlaneWatchFlagsResponse.Ok>()
                asOperator { api.deleteFlag(NAME, null) } shouldBe ControlPlaneDeleteFlagResponse.NoContent
            }
        }

        test("rule each flag of a service once, so that no second one stays without effect") {
            withParts { parts, _ ->
                val api = FlagsApi { parts }
                asOperator { api.putFlag(NAME, config) }.shouldBeInstanceOf<ControlPlanePutFlagResponse.Ok>()
                val second = config.copy(metadata = ControlPlaneMetadata(name = SECOND))
                asOperator { api.putFlag(SECOND, second) }.shouldBeInstanceOf<ControlPlanePutFlagResponse.Conflict>()
                asOperator { api.putFlag(SECOND, second.copy(service = PAYMENTS)) }
                    .shouldBeInstanceOf<ControlPlanePutFlagResponse.Ok>()
            }
        }

        test("name every version an instance may carry") {
            val longest = "1.0.0-" + "a".repeat(LONGEST_VERSION - "1.0.0-".length)
            val rule = ControlPlaneFlagRule(value = "true", versions = listOf(longest))
            rule.validate("rule").isValid shouldBe true
            rule.copy(versions = listOf(longest + "a")).validate("rule").isValid shouldBe false
        }
    }
})
