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

package com.davils.kortex.agent

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.fixture.configuration.LimitCheck
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.enrollment.Enrolled
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec

private const val NAME: String = "orders"
private const val HOST_LINE: String = "host: orders-0.prod.example"
private const val LONGEST: Int = 253

class AgentLimitsTest : FunSpec({
    context("the limits of the section agent") {
        test("are the same for the check and for the start") {
            val pki = TestPki.create()
            val enrolled = Enrolled(
                identity = pki.svid(NAME),
                subject = pki.idOf(NAME),
                anchors = listOf(pki.certificate),
                sequence = 1L,
            )
            val held = MeshCredentials.of(Crypto(), enrolled)
            val limits = LimitCheck(
                section = AgentSection,
                serializer = AgentModel.serializer(),
                materials = MemoryMaterials().materials(),
                builder = { AgentBuilder().apply { credentials = held } },
            )
            val accepted = listOf(
                "zone: zone-a",
                "hostId: node-7",
                "controlPlane: registry",
                "instanceTtl: 5m",
                "heartbeat: 5s\ninstanceTtl: 12s",
                "bundleRefresh: 1s",
                "bundleRefresh: 1h",
            )
            accepted.forEach { line -> limits.accepts("$HOST_LINE\n$line") }
            val refused = listOf(
                "zone: Zone A",
                "hostId: ''",
                "hostId: ${"n".repeat(LONGEST + 1)}",
                "controlPlane: Control Plane",
                "authority: '-authority'",
                "heartbeat: 5s\ninstanceTtl: 11s",
                "heartbeat: 9s\ninstanceTtl: 10s",
                "heartbeat: 99ms",
                "instanceTtl: 1s",
                "instanceTtl: 10500ms",
                "instanceTtl: 301s",
                "bundleRefresh: 999ms",
                "keyType: MlDsa65",
            )
            refused.forEach { line -> limits.refuses("$HOST_LINE\n$line") }
            limits.refuses("host: ${"h".repeat(LONGEST + 1)}")
        }
    }
})
