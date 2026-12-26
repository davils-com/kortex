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

package com.davils.kortex.example.people

import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Instant

private const val RFC_KEY: String = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQGEZA===="

class AuthenticatorAppTest : FunSpec({
    context("an authenticator app") {
        test("shows the last six digits of the codes RFC 6238 lists") {
            val app = AuthenticatorApp(Crypto())
            val codes = mapOf(59L to "119246", 1_111_111_109L to "084774", 20_000_000_000L to "737706")
            codes.forEach { (second, code) ->
                app.codeOf(RFC_KEY, Instant.fromEpochSeconds(second)) shouldBe code
            }
        }
    }
})
