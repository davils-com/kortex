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

import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.network.enrollment.MeshKeyTypes
import com.davils.krypt.core.algorithm.KeyType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val HOST: String = "orders-0.prod.example"
private const val NODE: String = "node-7"
private const val QUICK_REFUSALS: Int = 3

private const val HOST_LINE: String = "host: $HOST"

class AgentSectionTest : FunSpec({
    context("the section agent") {
        test("sets the registration of the instance and the primitives of the materials") {
            val text = yamlOf(
                HOST_LINE,
                "hostId: $NODE",
                "controlPlane: registry",
                "authority: issuer",
                "heartbeat: 2s",
                "instanceTtl: 20s",
                "enforceAccess: false",
                "keyType: P384",
            )
            val model = AgentSection.definition.valueOf(text)
            val materials = MemoryMaterials().materials()
            val prepared = AgentSection.prepare(model, materials)
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<AgentBuilder>>>().value
            val builder = AgentBuilder()
            configured.applyTo(builder)
            builder.crypto shouldBe materials.crypto
            builder.host shouldBe HOST
            builder.hostId shouldBe NODE
            builder.controlPlane shouldBe "registry"
            builder.authority shouldBe "issuer"
            builder.heartbeat shouldBe 2.seconds
            builder.instanceTtl shouldBe 20.seconds
            builder.isAccessEnforced shouldBe false
            builder.keyType shouldBe KeyType.P384
        }

        test("refuses a missing host, blank names and durations out of their range") {
            val text = yamlOf("controlPlane: ''", "heartbeat: 10m", "instanceTtl: 10m")
            val rejected = AgentSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING,
                ViolationCodes.INVALID,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
            )
            val quick = yamlOf(HOST_LINE, "authority: ''", "heartbeat: 1ms", "instanceTtl: 1ms")
            val refused = AgentSection.definition.resolutionOf(quick).shouldBeInstanceOf<Resolution.Rejected>()
            refused.diagnostics.count { diagnostic -> diagnostic.isError } shouldBe QUICK_REFUSALS
            listOf("500ms", "2h").forEach { refresh ->
                val slow = yamlOf(HOST_LINE, "bundleRefresh: $refresh")
                val outOfRange = AgentSection.definition.resolutionOf(slow).shouldBeInstanceOf<Resolution.Rejected>()
                outOfRange.diagnostics.count { diagnostic -> diagnostic.isError } shouldBe 1
            }
        }
    }

    context("the type of key of the section") {
        test("is refused when TLS has no signature scheme for it") {
            KeyType.entries.forEach { type ->
                val resolved = AgentSection.definition.resolutionOf(yamlOf(HOST_LINE, "keyType: ${type.name}"))
                (resolved is Resolution.Rejected) shouldBe (type !in MeshKeyTypes.allowed)
            }
        }
    }

    context("the model of the section") {
        test("reads, writes and shows every field") {
            val model = AgentModel(
                host = HOST,
                hostId = NODE,
                controlPlane = "registry",
                authority = "issuer",
                heartbeat = 2.seconds,
                instanceTtl = 20.seconds,
                bundleRefresh = 10.minutes,
                isAccessEnforced = false,
                keyType = KeyType.P384,
            )
            checkRoundTrips(AgentModel.serializer(), empty = AgentModel(), full = model)
            model shouldNotBe HOST
            model.hashCode() shouldBe model.hashCode()
            model.toString() shouldContain "hostId=\"$NODE\""
            AgentModel().toString() shouldContain "hostId=none"
        }
    }
})
