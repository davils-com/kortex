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

package com.davils.kortex.network.client

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.random.SecureEntropy
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.TestTimeSource

private const val PORT: Int = 9443
private const val CELL: String = "cell-a"
private const val REGION: String = "eu"

class EndpointPickerTest : FunSpec({
    context("the picker of the benchmarks") {
        test("picks an endpoint of the own region and none of another one") {
            val picker = EndpointPicker(
                balancing = Balancing.RoundRobin,
                entropy = SecureEntropy,
                timeSource = TestTimeSource(),
            )
            val near = Endpoint.Mesh(host = "10.0.0.1", port = Port(PORT), cell = CELL, region = REGION)
            val far = Endpoint.Mesh(host = "10.0.0.2", port = Port(PORT), cell = "cell-c", region = "us")
            picker.pick(endpoints = listOf(near, far), zone = null, cell = CELL, region = REGION) shouldBe near
            picker.pick(endpoints = listOf(far), zone = null, cell = CELL, region = REGION) shouldBe null
        }
    }
})
