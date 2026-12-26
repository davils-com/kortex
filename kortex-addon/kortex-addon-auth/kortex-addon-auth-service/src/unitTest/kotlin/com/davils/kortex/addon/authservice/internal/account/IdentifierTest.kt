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

package com.davils.kortex.addon.authservice.internal.account

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

private const val NAME: String = "miriam"
private const val LONGEST_LOCAL: Int = 64

private fun lookup(kind: IdentifierKind, text: String): String? = Identifier.of(kind, text)?.lookup

class IdentifierTest : FunSpec({
    context("an identifier") {
        test("is found however it is typed") {
            lookup(IdentifierKind.Username, " Miriam.K ") shouldBe "miriam.k"
            lookup(IdentifierKind.Email, "M.Keller@Example.ORG") shouldBe "m.keller@example.org"
            lookup(IdentifierKind.Email, "info@b\u00FCcher.example") shouldBe "info@xn--bcher-kva.example"
            lookup(IdentifierKind.Phone, "+49 (30) 123-45/67") shouldBe "+49301234567"
        }

        test("is refused when it is none") {
            val invalid = mapOf(
                IdentifierKind.Username to listOf("", ".a", "a.", "a b", "a@b", "m\u00FCller", "x".repeat(65)),
                IdentifierKind.Email to listOf(
                    "",
                    "a",
                    "@example.org",
                    "a@",
                    "a@localhost",
                    "a b@example.org",
                    "a@b@example.org",
                    "a@-x.org",
                    "a\r\nbcc:b@example.org",
                    "${"x".repeat(LONGEST_LOCAL)}@${"a.".repeat(LONGEST_LOCAL + 1)}${"b".repeat(LONGEST_LOCAL - 1)}",
                    "a@${"b.".repeat(2 * LONGEST_LOCAL)}example.org",
                    "${"x".repeat(LONGEST_LOCAL + 1)}@example.org",
                ),
                IdentifierKind.Phone to listOf("", "030123456", "+0123456789", "+49301x", "+1234567890123456"),
            )
            invalid.forEach { (kind, texts) -> texts.forEach { text -> lookup(kind, text) shouldBe null } }
        }

        test("tells its kind from the text a user signs in with") {
            Identifier.guess(NAME)?.kind shouldBe IdentifierKind.Username
            Identifier.guess("m@example.org")?.kind shouldBe IdentifierKind.Email
            Identifier.guess("+49301234567")?.kind shouldBe IdentifierKind.Phone
            Identifier.guess("not one") shouldBe null
        }

        test("equals another one by kind and lookup and hides its value") {
            val identifier = Identifier.of(IdentifierKind.Username, "Miriam")
            identifier shouldBe Identifier.of(IdentifierKind.Username, NAME)
            identifier shouldNotBe Identifier.of(IdentifierKind.Username, "ada")
            Identifier.of(IdentifierKind.Email, "m@example.org") shouldNotBe identifier
            identifier?.equals(NAME) shouldBe false
            identifier.hashCode() shouldBe Identifier.of(IdentifierKind.Username, NAME).hashCode()
            identifier.shouldNotBeNull().toString() shouldBe "Identifier(Username)"
        }
    }
})
