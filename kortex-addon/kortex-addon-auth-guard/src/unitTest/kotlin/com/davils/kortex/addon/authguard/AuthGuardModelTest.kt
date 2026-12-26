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

package com.davils.kortex.addon.authguard

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.valueOf
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val full: AuthGuardModel = AuthGuardModel(
    service = "accounts",
    audience = "https://orders.example.org",
    updateTime = 5.seconds,
    outageTime = 1.minutes,
    criticalOutageTime = 2.seconds,
    trustedProxies = listOf("10.0.0.0/8"),
)

private const val LONG: Int = 1_000

class AuthGuardModelTest : FunSpec({
    context("the section auth-guard") {
        test("keeps its value over a round trip") {
            checkRoundTrips(serializer = AuthGuardModel.serializer(), empty = AuthGuardModel(), full = full)
            full shouldNotBe AuthGuardModel()
            full.hashCode() shouldNotBe AuthGuardModel().hashCode()
            full.toString() shouldNotBe AuthGuardModel().toString()
            (full == Any()) shouldBe false
            "${AuthGuardModel()}" shouldContain "none"
        }

        test("refuses what the addon cannot work with") {
            AuthGuardSection.definition.valueOf("service: auth-2\naudience: orders\nupdateTime: 1m")
            val refused = listOf(
                "service: Auth",
                "service: ''",
                "audience: ''",
                "audience: 'two words'",
                """audience: "bell\u0007"""",
                "audience: ${"a".repeat(LONG)}",
                "updateTime: 99ms",
                "updateTime: 61s",
                "outageTime: 9s",
                "outageTime: 61m",
                "criticalOutageTime: 0s",
                "proxies: [ten]",
            )
            refused.forEach { text -> shouldThrowAny { AuthGuardSection.definition.valueOf(text) } }
        }

        test("gives its values to the builder") {
            val outcome = AuthGuardSection.prepare(full, MemoryMaterials().materials())
            val prepared = outcome.shouldBeInstanceOf<Outcome.Success<*>>()
            prepared.value shouldNotBe null
        }
    }
})
