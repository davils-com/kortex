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

package com.davils.kortex.agent

import com.davils.kaddon.core.Limits
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kortex.testing.withTestService
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private val domain: TrustDomain = TrustDomain.of("prod.example")

class ServiceNameTest : FunSpec({
    context("the name of a service") {
        test("is always a segment of its SPIFFE id") {
            listOf("a", "payments-2", "p".repeat(Limits.MAX_NAME_LENGTH)).forEach { name ->
                withTestService(name = name, configure = { }) { tested ->
                    val subject = domain.idOf("service", tested.identity.name)
                    subject.text shouldBe "spiffe://prod.example/service/$name"
                }
            }
        }

        test("is refused when it could name another path or another service") {
            listOf("", "a/b", "..", "Payments", "pay ments", "p".repeat(Limits.MAX_NAME_LENGTH + 1)).forEach { name ->
                shouldThrow<ValidationException> { withTestService(name = name, configure = { }) { } }
            }
        }
    }
})
