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

package com.davils.kortex.addon.authservice.internal.registration

import com.davils.kortex.addon.authservice.FieldKind
import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.RegistrationField
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.maps.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

private const val NAME: String = "value"
private const val SEVEN: String = "7"
private const val ISSUE: String = "2"
private const val LEAP_DAY: String = "2024-02-29"
private const val DECLINED: String = "false"
private const val REFUSED: String = "a"
private const val CHOSEN: String = "b"
private const val UNPAIRED: String = """"a\uD83D""""

private fun quoted(text: String): String = "${JsonPrimitive(text)}"

private fun check(field: RegistrationField, json: String): FieldCheck =
    FieldChecks(listOf(field)).check(Json.parseToJsonElement(json).jsonObject)

private fun problem(field: RegistrationField, value: String): FieldProblem? =
    check(field, """{"$NAME": $value}""").problems[NAME]

private fun stored(field: RegistrationField, value: String): String =
    check(field, """{"$NAME": $value}""").values.joinToString { found -> "${found.value}" }

class FieldChecksTest : FunSpec({
    context("the fields of a registration") {
        test("are stored in one form, however they are typed") {
            stored(RegistrationField(NAME), quoted(" Acme ")) shouldBe quoted("Acme")
            stored(RegistrationField(NAME, FieldKind.Email), quoted("A@B.org")) shouldBe quoted("a@b.org")
            stored(RegistrationField(NAME, FieldKind.Phone), quoted("+49 30 1234567")) shouldBe quoted("+49301234567")
            stored(RegistrationField(NAME, FieldKind.Date), quoted(LEAP_DAY)) shouldBe quoted(LEAP_DAY)
            stored(RegistrationField(NAME, FieldKind.Number), "12") shouldBe "12"
            stored(RegistrationField(NAME, FieldKind.Flag), DECLINED) shouldBe DECLINED
            val choice = RegistrationField(name = NAME, kind = FieldKind.Choice, offered = listOf("first", CHOSEN))
            stored(choice, quoted(CHOSEN)) shouldBe quoted(CHOSEN)
            val consent = RegistrationField(name = NAME, kind = FieldKind.Consent, version = ISSUE)
            stored(consent, "true") shouldBe """{"accepted":true,"version":"2"}"""
        }

        test("are refused when they are of another kind") {
            val choice = RegistrationField(name = NAME, kind = FieldKind.Choice, offered = listOf(REFUSED))
            val consent = RegistrationField(name = NAME, kind = FieldKind.Consent, version = ISSUE)
            listOf(
                RegistrationField(NAME) to SEVEN,
                RegistrationField(NAME) to """["a"]""",
                RegistrationField(NAME) to quoted("a\u0000b"),
                RegistrationField(NAME) to UNPAIRED,
                RegistrationField(NAME, FieldKind.Email) to quoted("a"),
                RegistrationField(NAME, FieldKind.Email) to SEVEN,
                RegistrationField(NAME, FieldKind.Phone) to SEVEN,
                RegistrationField(NAME, FieldKind.Date) to SEVEN,
                RegistrationField(NAME, FieldKind.Flag) to SEVEN,
                choice to SEVEN,
                consent to SEVEN,
                RegistrationField(NAME, FieldKind.Phone) to quoted("030"),
                RegistrationField(NAME, FieldKind.Date) to quoted("2025-02-29"),
                RegistrationField(NAME, FieldKind.Number) to quoted("7"),
                RegistrationField(NAME, FieldKind.Number) to "7.5",
                RegistrationField(NAME, FieldKind.Flag) to quoted("true"),
                choice to quoted(CHOSEN),
                consent to quoted("true"),
            ).forEach { (field, value) -> problem(field, value) shouldBe FieldProblem.Malformed }
        }

        test("keep their limits, at the limit and one past it") {
            val text = RegistrationField(name = NAME, least = 2, most = 3)
            listOf("a", "ab", "abc", "abcd").map { value -> problem(text, quoted(value)) } shouldBe
                listOf(FieldProblem.OutOfRange, null, null, FieldProblem.OutOfRange)
            val number = RegistrationField(name = NAME, kind = FieldKind.Number, least = 2, most = 3)
            listOf("1", "2", "3", "4").map { value -> problem(number, value) } shouldBe
                listOf(FieldProblem.OutOfRange, null, null, FieldProblem.OutOfRange)
        }

        test("may be left out unless they are required") {
            val required = RegistrationField(name = NAME, isRequired = true)
            listOf("null", quoted(""), quoted(" ")).forEach { value ->
                problem(required, value) shouldBe FieldProblem.Missing
                problem(RegistrationField(NAME), value) shouldBe null
            }
            check(required, "{}").problems shouldBe mapOf(NAME to FieldProblem.Missing)
            check(RegistrationField(NAME), "{}").problems.shouldBeEmpty()
        }

        test("demand a required consent and refuse a field nobody asked for") {
            val required = RegistrationField(name = NAME, kind = FieldKind.Consent, isRequired = true, version = ISSUE)
            problem(required, DECLINED) shouldBe FieldProblem.Declined
            val optional = RegistrationField(name = NAME, kind = FieldKind.Consent, version = ISSUE)
            problem(optional, DECLINED) shouldBe null
            check(optional, """{"other": 1}""").problems shouldBe mapOf("other" to FieldProblem.Unknown)
        }
    }
})
