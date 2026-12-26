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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private fun isValid(minimum: Int, maximum: Int): Boolean =
    PasswordRules(minimumLength = minimum, maximumLength = maximum).validate("rules").isValid

class PasswordRulesTest : FunSpec({
    context("the rules for a password") {
        test("accept lengths up to their limits and refuse one past them") {
            isValid(minimum = PasswordRules.SHORTEST, maximum = PasswordRules.LONGEST) shouldBe true
            isValid(minimum = PasswordRules.ACCEPTED, maximum = PasswordRules.ACCEPTED) shouldBe true
            listOf(
                PasswordRules.SHORTEST - 1 to PasswordRules.ACCEPTED,
                PasswordRules.SHORTEST to PasswordRules.ACCEPTED - 1,
                PasswordRules.SHORTEST to PasswordRules.LONGEST + 1,
                PasswordRules.ACCEPTED + 1 to PasswordRules.ACCEPTED,
            ).forEach { (minimum, maximum) -> isValid(minimum = minimum, maximum = maximum) shouldBe false }
        }

        test("show themselves") {
            PasswordRules().toString() shouldBe "PasswordRules(length=12..256, isPersonalRefused=true)"
        }
    }
})
