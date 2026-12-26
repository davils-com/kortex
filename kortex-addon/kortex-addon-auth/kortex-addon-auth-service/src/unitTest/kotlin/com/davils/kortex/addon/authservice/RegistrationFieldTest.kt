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

package com.davils.kortex.addon.authservice

import com.davils.kore.core.validation.validate
import com.davils.kore.core.validation.violation.ViolationCode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val MOST: Long = 4_096

private fun codesOf(field: RegistrationField): Set<ViolationCode> {
    val errors = field.validate("field").errors
    return errors.map { violation -> violation.code }.toSet()
}

class RegistrationFieldTest : FunSpec({
    context("a field of the registration") {
        test("is described by its name, its kind and its limits") {
            val field = RegistrationField(name = "company", most = MOST)
            field.toString() shouldBe "RegistrationField(company, Text)"
            RegistrationField(name = "terms", kind = FieldKind.Consent, version = "1").version shouldBe "1"
        }

        test("is refused when its description contradicts itself") {
            listOf(
                RegistrationField(name = "Company"),
                RegistrationField(name = "email"),
                RegistrationField(name = "a", least = 2, most = 1),
                RegistrationField(name = "a", most = MOST + 1),
                RegistrationField(name = "a", most = -1),
                RegistrationField(name = "a", kind = FieldKind.Choice),
                RegistrationField(name = "a", offered = listOf("b")),
                RegistrationField(name = "a", kind = FieldKind.Consent),
                RegistrationField(name = "a", version = "1"),
            ).forEach { field -> codesOf(field) shouldBe setOf(ViolationCodes.INVALID_FIELD) }
        }
    }
})
