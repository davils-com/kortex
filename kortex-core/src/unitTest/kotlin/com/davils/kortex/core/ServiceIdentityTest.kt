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

package com.davils.kortex.core

import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.identity.generator.UuidGenerator
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kore.core.version.SemanticVersion
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val NAME: String = "payment-gateway"
private const val VERSION: String = "1.4.0"
private const val FIRST: String = "019ad1e0-0000-7000-8000-000000000001"
private const val NAME_PATH: String = "name"
private const val VERSION_PATH: String = "version"
private const val SECOND: String = "019ad1e0-0000-7000-8000-000000000002"

private fun fixed(text: String): UuidGenerator<UuidV7> = UuidGenerator { UuidV7.parse(text) }

private fun identity(name: String = NAME, version: String = VERSION, instance: String = FIRST): ServiceIdentity =
    serviceIdentity(instances = fixed(instance)) {
        this.name = name
        this.version = version
    }

private fun refusalsOf(name: String, version: String): List<Pair<String, ViolationCode>> {
    val refusal = shouldThrow<ValidationException> { identity(name = name, version = version) }
    return refusal.report.errors.map { violation -> violation.path.toString() to violation.code }
}

private fun nameRefusalOf(name: String): List<Pair<String, ViolationCode>> = refusalsOf(name = name, version = VERSION)

class ServiceIdentityTest : FunSpec({
    context("a valid identity") {
        test("keeps its name, its version and the drawn instance") {
            val described = identity(version = "2.0.0-rc.1")
            described.name shouldBe NAME
            described.version shouldBe SemanticVersion.parse("2.0.0-rc.1")
            described.instance shouldBe UuidV7.parse(FIRST)
        }

        test("accepts a name of the longest length") {
            val longest = "a".repeat(Limits.MAX_SERVICE_NAME_LENGTH)
            identity(name = longest).name shouldBe longest
        }

        test("draws a new instance for every description by default") {
            val first = serviceIdentity {
                name = NAME
                version = VERSION
            }
            val second = serviceIdentity {
                name = NAME
                version = VERSION
            }
            first.instance shouldNotBe second.instance
        }
    }

    context("the name") {
        test("refuses a missing name") {
            nameRefusalOf("") shouldContainExactlyInAnyOrder listOf(NAME_PATH to ViolationCodes.INVALID_NAME)
        }

        test("refuses a name one past the longest length") {
            val long = "a".repeat(Limits.MAX_SERVICE_NAME_LENGTH + 1)
            nameRefusalOf(long) shouldContainExactlyInAnyOrder listOf(NAME_PATH to ViolationCodes.INVALID_NAME)
        }

        test("refuses upper case, a leading digit, a trailing dash and doubled dashes") {
            listOf("Orders", "1orders", "orders-", "pay--ment", "pay ment", "orders.eu").forEach { name ->
                nameRefusalOf(name) shouldContainExactlyInAnyOrder listOf(NAME_PATH to ViolationCodes.INVALID_NAME)
            }
        }

        test("never accepts a name with a character outside the label alphabet") {
            checkAll(Arb.string(minSize = 1, maxSize = 80)) { candidate ->
                val isLabel = Regex("[a-z]([a-z0-9]*(-[a-z0-9]+)*)?").matches(candidate) &&
                    candidate.length <= Limits.MAX_SERVICE_NAME_LENGTH
                val builder = ServiceIdentityBuilder(UuidV7.parse(FIRST))
                builder.name = candidate
                builder.version = VERSION
                builder.validate().isValid shouldBe isLabel
            }
        }
    }

    context("the version") {
        test("refuses a missing and a malformed version") {
            listOf("", "1.4", "v1.4.0", "1.4.0-").forEach { version ->
                refusalsOf(name = NAME, version = version) shouldContainExactlyInAnyOrder
                    listOf(VERSION_PATH to ViolationCodes.INVALID_VERSION)
            }
        }

        test("refuses a version one past the longest length") {
            val long = "1.0.0-" + "a".repeat(Limits.MAX_VERSION_LENGTH - "1.0.0-".length + 1)
            refusalsOf(name = NAME, version = long) shouldContainExactlyInAnyOrder
                listOf(VERSION_PATH to ViolationCodes.INVALID_VERSION)
        }

        test("reports a bad name and a bad version at once") {
            refusalsOf(name = "Bad", version = "bad") shouldContainExactlyInAnyOrder listOf(
                NAME_PATH to ViolationCodes.INVALID_NAME,
                VERSION_PATH to ViolationCodes.INVALID_VERSION,
            )
        }
    }

    context("the builder") {
        test("is sealed once it was evaluated") {
            val builder = ServiceIdentityBuilder(UuidV7.parse(FIRST))
            builder.name = NAME
            builder.version = VERSION
            builder.build()
            shouldThrow<IllegalStateException> { builder.name = "other" }
            shouldThrow<IllegalStateException> { builder.version = "2.0.0" }
        }
    }

    context("equality") {
        test("compares the name, the version and the instance") {
            identity() shouldBe identity()
            identity().hashCode() shouldBe identity().hashCode()
            identity() shouldNotBe identity(instance = SECOND)
            identity() shouldNotBe identity(name = "orders")
            identity() shouldNotBe identity(version = "1.4.1")
            identity().equals(NAME) shouldBe false
        }

        test("shows the name, the version and the instance") {
            identity().toString() shouldBe "$NAME/$VERSION@$FIRST"
        }
    }
})
