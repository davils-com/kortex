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

package com.davils.kortex.core.launch

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.version.SemanticVersion
import com.davils.kortex.core.launch.fixture.GreeterSection
import com.davils.kortex.core.launch.fixture.Vault
import com.davils.kortex.fixture.configuration.MemoryMaterials
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private const val SECRET_OUTPUT: String = "output that stays out of toString"
private const val ORDERS: String = "orders"
private const val LONGEST_NAME: Int = 63

private fun exitOf(code: Int): LaunchExit = LaunchExit(code = code, output = SECRET_OUTPUT, errors = "")

class ValuesTest : FunSpec({
    context("an exit") {
        test("compares its code and texts and shows only their lengths") {
            val exit = exitOf(LaunchExit.SUCCESS)
            exit shouldBe exitOf(LaunchExit.SUCCESS)
            exit.hashCode() shouldBe LaunchExit(
                code = LaunchExit.SUCCESS,
                output = SECRET_OUTPUT,
                errors = "",
            ).hashCode()
            exit shouldNotBe LaunchExit(code = LaunchExit.USAGE, output = SECRET_OUTPUT, errors = "")
            exit.equals(SECRET_OUTPUT) shouldBe false
            exit.toString() shouldNotContain SECRET_OUTPUT
            exit.toString() shouldContain "code=0"
        }
    }

    context("the declaration of an application") {
        test("accepts lower-case kebab names only") {
            listOf(ORDERS, "order-2", "a").forEach { name -> isKebab(name) shouldBe true }
            listOf(
                "",
                "Orders",
                "2orders",
                "orders-",
                "-orders",
                "or--ders",
                "or_ders", "or.ders", "or~ders",
                "a".repeat(LONGEST_NAME + 1),
            ).forEach { name ->
                isKebab(name) shouldBe false
            }
        }

        test("shows its name, its version and its sections") {
            val builder = LaunchBuilder()
            builder.name = ORDERS
            builder.version = SemanticVersion.parse("1.0.0")
            builder.crypto = builder.crypto
            builder.sections(GreeterSection)
            builder.kortex { }
            val built = builder.build()
            built.toString() shouldContain ORDERS
            built.toString() shouldContain "greeter"
        }

        test("shows a declaration without a version and never hands that version out") {
            val undeclared = LaunchConfiguration(
                name = ORDERS,
                declared = null,
                crypto = LaunchBuilder().crypto,
                sections = emptyList(),
                resolvers = emptyList(),
                assembly = null,
            )
            undeclared.toString() shouldContain "version=none"
            shouldThrow<IllegalStateException> { undeclared.version }
        }
    }

    context("the resolvers of an application") {
        test("must each have a scheme of their own") {
            val builder = LaunchBuilder()
            builder.name = ORDERS
            builder.version = SemanticVersion.parse("1.0.0")
            builder.secrets(Vault)
            builder.secrets(Vault)
            builder.kortex { }
            val codes = builder.validate().errors.map { violation -> violation.code }
            codes shouldBe listOf(ViolationCodes.DUPLICATE_SCHEME)
        }
    }

    context("the settings of an application") {
        test("refuse a section that was not declared and show no value") {
            val settings = Settings(
                profiles = listOf("staging"),
                fingerprint = "sha256:00",
                materials = MemoryMaterials().materials(),
                configured = emptyMap(),
            )
            shouldThrow<IllegalArgumentException> { settings[GreeterSection] }
            settings.toString() shouldContain "staging"
            settings.toString() shouldContain "sha256:00"
        }
    }
})
