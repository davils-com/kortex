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

package com.davils.kortex.addon.authservice.internal.secret

import com.davils.krypt.core.SecretText
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe

private const val DIGEST_BYTES: Int = 32
private const val LENGTH: Int = 43
private const val COUNT: Int = 100

class SecretTokensTest : FunSpec({
    context("a token") {
        test("is new every time and found again by its digest") {
            val tokens = SecretTokens(Crypto())
            val digests = List(COUNT) { tokens.digestOrNull(tokens.next()).shouldNotBeNull() }
            digests.toSet().size shouldBe COUNT
            digests.first().size shouldBe DIGEST_BYTES
            val token = tokens.next()
            tokens.digestOrNull(token) shouldBe tokens.digestOrNull(token)
        }

        test("of another length has no digest") {
            val tokens = SecretTokens(Crypto())
            listOf("", "x", "x".repeat(LENGTH - 1), "x".repeat(LENGTH + 1)).forEach { text ->
                tokens.digestOrNull(SecretText.of(text)) shouldBe null
            }
        }
    }
})
