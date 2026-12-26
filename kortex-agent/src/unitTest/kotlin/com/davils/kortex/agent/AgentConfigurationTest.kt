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
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.network.enrollment.MeshKeyTypes
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.primitive.Crypto
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val HOST: String = "10.0.0.7"
private const val TOO_LONG: Int = 254
private const val MISSING_WITHOUT_MATERIAL: Int = 3

private fun codesOf(configure: AgentBuilder.() -> Unit): List<ViolationCode> {
    val builder = AgentBuilder()
    builder.configure()
    val refusal = shouldThrow<ValidationException> { builder.build() }
    return refusal.report.errors.map { violation -> violation.code }
}

class AgentConfigurationTest : FunSpec({
    context("the description of an agent") {
        test("needs its primitives, its credentials and a host, and keeps its names and durations in range") {
            codesOf { } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING,
                ViolationCodes.MISSING,
                ViolationCodes.MISSING,
            )
            val codes = codesOf {
                host = "x".repeat(TOO_LONG)
                hostId = ""
                controlPlane = "Control Plane"
                authority = "-"
                heartbeat = 10.milliseconds
                instanceTtl = 1_500.milliseconds
            }
            codes shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING,
                ViolationCodes.MISSING,
                ViolationCodes.MISSING,
                ViolationCodes.INVALID,
                ViolationCodes.INVALID,
                ViolationCodes.INVALID,
                ViolationCodes.OUT_OF_RANGE,
                ViolationCodes.OUT_OF_RANGE,
            )
            codesOf {
                host = HOST
                hostId = "node-a"
                heartbeat = 10.seconds
                instanceTtl = 10.seconds
            }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 1
            codesOf {
                host = HOST
                heartbeat = 2.minutes
                instanceTtl = 10.minutes
            }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 2
        }

        test("refuses a type of key TLS has no signature scheme for and names the allowed ones") {
            val builder = AgentBuilder()
            builder.host = HOST
            builder.keyType = KeyType.MlDsa65
            val refusal = shouldThrow<ValidationException> { builder.build() }
            val refused = refusal.report.errors.single { violation -> violation.code == ViolationCodes.INVALID }
            refused.message shouldContain "P256, P384, P521, Ed25519, Ed448, Rsa3072, Rsa4096"
            KeyType.entries.forEach { type ->
                val isRefused = codesOf {
                    host = HOST
                    keyType = type
                }.contains(ViolationCodes.INVALID)
                isRefused shouldBe (type !in MeshKeyTypes.allowed)
            }
        }

        test("reads the anchors at most every second and at least every hour") {
            codesOf {
                host = HOST
                bundleRefresh = AgentBuilder.MIN_BUNDLE_REFRESH
            }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 0
            codesOf {
                host = HOST
                bundleRefresh = AgentBuilder.MIN_BUNDLE_REFRESH - 1.milliseconds
            }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 1
            codesOf {
                host = HOST
                bundleRefresh = AgentBuilder.MAX_BUNDLE_REFRESH + 1.milliseconds
            }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 1
        }

        test("keeps serving for at most a minute after it left the endpoints") {
            listOf(Duration.ZERO, AgentBuilder.DEFAULT_SETTLE, AgentBuilder.MAX_SETTLE).forEach { fitting ->
                codesOf {
                    host = HOST
                    settle = fitting
                }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 0
            }
            listOf((-1).milliseconds, AgentBuilder.MAX_SETTLE + 1.milliseconds).forEach { outside ->
                codesOf {
                    host = HOST
                    settle = outside
                }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 1
            }
        }

        test("names each range it leaves") {
            codesOf { host = " " }.count { code -> code == ViolationCodes.MISSING } shouldBe MISSING_WITHOUT_MATERIAL
            codesOf {
                host = HOST
                heartbeat = 2.seconds
                instanceTtl = 2.seconds
            }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 1
            codesOf {
                host = HOST
                heartbeat = 500.milliseconds
                instanceTtl = 1_500.milliseconds
            }.count { code -> code == ViolationCodes.OUT_OF_RANGE } shouldBe 1
            codesOf {
                host = HOST
                hostId = "x".repeat(TOO_LONG)
            }.count { code -> code == ViolationCodes.INVALID } shouldBe 1
        }

        test("hands out its material only when it holds it") {
            val missing = AgentConfiguration(
                crypto = null,
                credentials = null,
                discovery = null,
                host = HOST,
                hostId = null,
                zone = null,
                controlPlane = AgentBuilder.DEFAULT_CONTROL_PLANE,
                authority = AgentBuilder.DEFAULT_AUTHORITY,
                heartbeat = AgentBuilder.DEFAULT_HEARTBEAT,
                instanceTtl = AgentBuilder.DEFAULT_INSTANCE_TTL,
                bundleRefresh = AgentBuilder.DEFAULT_BUNDLE_REFRESH,
                settle = AgentBuilder.DEFAULT_SETTLE,
                isAccessEnforced = true,
                keyType = KeyType.P256,
            )
            shouldThrow<IllegalStateException> { missing.material() }
            val partial = AgentConfiguration(
                crypto = Crypto(),
                credentials = null,
                discovery = null,
                host = HOST,
                hostId = null,
                zone = null,
                controlPlane = AgentBuilder.DEFAULT_CONTROL_PLANE,
                authority = AgentBuilder.DEFAULT_AUTHORITY,
                heartbeat = AgentBuilder.DEFAULT_HEARTBEAT,
                instanceTtl = AgentBuilder.DEFAULT_INSTANCE_TTL,
                bundleRefresh = AgentBuilder.DEFAULT_BUNDLE_REFRESH,
                settle = AgentBuilder.DEFAULT_SETTLE,
                isAccessEnforced = true,
                keyType = KeyType.P256,
            )
            shouldThrow<IllegalStateException> { partial.material() }
            missing.toString() shouldContain HOST
        }

        test("keeps its defaults and shows no secret") {
            val builder = AgentBuilder()
            builder.host = HOST
            builder.isAccessEnforced = false
            builder.discovery = MeshDiscovery()
            builder.keyType shouldBe KeyType.P256
            builder.keyType = KeyType.P384
            builder.crypto shouldBe null
            builder.credentials shouldBe null
            builder.discovery?.services shouldBe emptySet()
            builder.hostId shouldBe null
            builder.heartbeat shouldBe AgentBuilder.DEFAULT_HEARTBEAT
            builder.instanceTtl shouldBe AgentBuilder.DEFAULT_INSTANCE_TTL
            builder.isAccessEnforced shouldBe false
            builder.host shouldBe HOST
            AgentBuilder.MIN_INSTANCE_TTL shouldBe 2.seconds
            builder.controlPlane shouldBe AgentBuilder.DEFAULT_CONTROL_PLANE
            builder.authority shouldBe AgentBuilder.DEFAULT_AUTHORITY
            val refusal = shouldThrow<ValidationException> { builder.build() }
            refusal.report.errors.size shouldBe 2
            shouldThrow<IllegalStateException> { builder.host = "other" }
        }
    }
})
