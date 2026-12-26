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

import com.davils.kapi.runtime.core.response.Headers
import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString

private const val BAD_REQUEST: Int = 400
private const val FORBIDDEN: Int = 403
private const val BAD_GATEWAY: Int = 502
private const val UNAVAILABLE: Int = 503
private const val UNEXPECTED: String = "unexpected"
private const val MALFORMED: String = "malformed"
private const val REASON: String = "no JSON"

private val denied: ControlPlaneError = ControlPlaneError(ControlPlaneErrorCode.DENIED)
private val denial: String = ControlPlaneErrorCode.DENIED.toString()
private val none: Headers = Headers.Empty

class RefusalTest : FunSpec({
    context("the refusal of the control plane") {
        test("carries the status and the code of every answer that refuses an instance") {
            val refusals = listOf(
                ControlPlanePutInstanceResult.BadRequest(denied, none) to Refusal(BAD_REQUEST, denial),
                ControlPlanePutInstanceResult.Forbidden(denied, none) to Refusal(FORBIDDEN, denial),
                ControlPlanePutInstanceResult.ServiceUnavailable(denied, none) to Refusal(UNAVAILABLE, denial),
                ControlPlanePutInstanceResult.Unexpected(BAD_GATEWAY, none, ByteString()) to
                    Refusal(BAD_GATEWAY, UNEXPECTED),
                ControlPlanePutInstanceResult.Malformed(BAD_GATEWAY, REASON) to Refusal(BAD_GATEWAY, MALFORMED),
            )
            refusals.forEach { (result, refusal) -> refusalOf(result) shouldBe refusal }
            refusalOf(ControlPlanePutInstanceResult.Conflict(denied, none)).shouldBeNull()
        }

        test("carries the status and the code of every answer that refuses a heartbeat") {
            val refusals = listOf(
                ControlPlaneHeartbeatInstanceResult.Forbidden(denied, none) to Refusal(FORBIDDEN, denial),
                ControlPlaneHeartbeatInstanceResult.ServiceUnavailable(denied, none) to Refusal(UNAVAILABLE, denial),
                ControlPlaneHeartbeatInstanceResult.Unexpected(BAD_GATEWAY, none, ByteString()) to
                    Refusal(BAD_GATEWAY, UNEXPECTED),
                ControlPlaneHeartbeatInstanceResult.Malformed(BAD_GATEWAY, REASON) to Refusal(BAD_GATEWAY, MALFORMED),
            )
            refusals.forEach { (result, refusal) -> refusalOf(result) shouldBe refusal }
            refusalOf(ControlPlaneHeartbeatInstanceResult.NotFound(denied, none)).shouldBeNull()
        }

        test("is definitive only for a request the control plane will never take") {
            val statuses = listOf(BAD_REQUEST, FORBIDDEN, BAD_GATEWAY, UNAVAILABLE)
            val definitive = statuses.filter { status -> Refusal(status, UNEXPECTED).isDefinitive }
            definitive shouldBe listOf(BAD_REQUEST, FORBIDDEN)
        }
    }
})
