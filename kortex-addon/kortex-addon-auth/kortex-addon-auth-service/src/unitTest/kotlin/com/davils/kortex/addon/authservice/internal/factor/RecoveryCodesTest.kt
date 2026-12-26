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

package com.davils.kortex.addon.authservice.internal.factor

import com.davils.kortex.addon.authservice.fixture.ringOf
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldMatch

private const val ACCOUNT: String = "a1"
private const val CODE: String = "01abc-defgh-jkmn1"
private const val COUNT: Int = 10
private const val OVERLONG: Int = 65

private val pepper = ringOf("p1").current

class RecoveryCodesTest : FunSpec({
    context("the recovery codes") {
        test("are readable and different") {
            val codes = RecoveryCodes(Crypto()).next(COUNT)
            codes.toSet().size shouldBe COUNT
            codes.forEach { code -> code shouldMatch "[0-9a-hjkmnp-tv-z]{5}(-[0-9a-hjkmnp-tv-z]{5}){2}" }
        }

        test("are found again as people type them") {
            val codes = RecoveryCodes(Crypto())
            val expected = codes.digestOrNull(code = CODE, account = ACCOUNT, pepper = pepper).shouldNotBeNull()
            listOf("01ABC-DEFGH-JKMN1", "o1abc defgh jkmnl", " OIabcdefghjkmnI ").forEach { typed ->
                codes.digestOrNull(code = typed, account = ACCOUNT, pepper = pepper) shouldBe expected
            }
            codes.digestOrNull(code = CODE, account = "a2", pepper = pepper) shouldNotBe expected
            codes.digestOrNull(code = CODE, account = ACCOUNT, pepper = ringOf("p2").current) shouldNotBe expected
        }

        test("have no digest when they are no codes") {
            val codes = RecoveryCodes(Crypto())
            val short = "01abc-defgh-jkmn"
            val invalid = listOf("", short, "${short}12", "${short}u", "0".repeat(OVERLONG))
            invalid.forEach { typed ->
                codes.digestOrNull(code = typed, account = ACCOUNT, pepper = pepper) shouldBe null
            }
        }
    }
})
