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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.PasswordRules
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val LEAKED: String = "correct horse battery"
private const val EMOJI: String = "\uD83D\uDD11"

private val rules = PasswordRules(maximumLength = PasswordRules.ACCEPTED)

private suspend fun problems(password: String, identifiers: List<String> = emptyList()): Set<PasswordProblem> {
    val inspection = PasswordInspection(rules) { text -> text == SecretText.of(LEAKED) }
    return inspection.problems(SecretText.of(password), identifiers)
}

class PasswordInspectionTest : FunSpec({
    context("the inspection of a new password") {
        test("counts characters, not UTF-16 units") {
            problems(EMOJI.repeat(rules.minimumLength)) shouldBe emptySet()
            problems(EMOJI.repeat(rules.minimumLength - 1)) shouldBe setOf(PasswordProblem.TooShort)
            problems(EMOJI.repeat(rules.maximumLength)) shouldBe emptySet()
            problems("x".repeat(rules.maximumLength + 1)) shouldBe setOf(PasswordProblem.TooLong)
            problems("x".repeat(rules.maximumLength * 2 + 1)) shouldBe setOf(PasswordProblem.TooLong)
        }

        test("refuses a known password and a broken text") {
            problems(LEAKED) shouldBe setOf(PasswordProblem.Known)
            problems("a long password \uD83D") shouldBe setOf(PasswordProblem.Malformed)
        }

        test("refuses a password with an identifier of its user, unless the rules allow it") {
            val identifiers = listOf("Miriam", "m.keller@example.org", "abc")
            listOf("my name is miriam", "M.KELLER-2026!", "xx m.keller@example.org").forEach { password ->
                problems(password, identifiers) shouldBe setOf(PasswordProblem.Personal)
            }
            problems("abc and a lot more", identifiers) shouldBe emptySet()
            val allowing = PasswordInspection(PasswordRules(isPersonalRefused = false)) { false }
            allowing.problems(SecretText.of("my name is miriam"), identifiers) shouldBe emptySet()
        }
    }
})
