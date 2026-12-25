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

package com.davils.kortex.controlplane

import com.davils.kortex.fixture.configuration.LimitCheck
import com.davils.kortex.fixture.configuration.MemoryMaterials
import io.kotest.core.spec.style.FunSpec

private const val DOMAIN_LINE: String = "trustDomain: prod.example"

class ControlPlaneLimitsTest : FunSpec({
    context("the limits of the section control-plane") {
        test("are the same for the check and for the start") {
            val limits = LimitCheck(
                section = ControlPlaneSection,
                serializer = ControlPlaneModel.serializer(),
                materials = MemoryMaterials().materials(),
                builder = ::ControlPlaneBuilder,
            )
            val accepted = listOf(
                "admins: ['spiffe://prod.example/service/operator']",
                "instanceTtl: 2s",
                "instanceTtl: 5m",
                "leadership: 2s",
                "leadership: 1m",
            )
            accepted.forEach { line -> limits.accepts("$DOMAIN_LINE\n$line") }
            val refused = listOf(
                "admins: ['spiffe://other.example/service/operator']",
                "admins: [operator]",
                "instanceTtl: 1s",
                "instanceTtl: 301s",
                "leadership: 1s",
                "leadership: 61s",
                "cell: Cell A",
                "zones: [Zone A]",
            )
            refused.forEach { line -> limits.refuses("$DOMAIN_LINE\n$line") }
        }
    }
})
