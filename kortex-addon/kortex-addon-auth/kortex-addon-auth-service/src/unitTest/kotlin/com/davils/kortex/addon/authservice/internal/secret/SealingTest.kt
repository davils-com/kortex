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

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.fixture.ringOf
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val PURPOSE: String = "totp tenant account"

private val plaintext = "a secret".encodeToByteString()
private val crypto = Crypto()

private fun ByteString.flipped(index: Int): ByteString {
    val bytes = toByteArray()
    bytes[index] = (bytes[index].toInt() xor 1).toByte()
    return ByteString(bytes)
}

class SealingTest : FunSpec({
    context("a sealed value") {
        test("opens with its key and purpose, also after the key was rotated") {
            val original = Sealing(crypto) { ringOf("k1") }
            val sealed = original.seal(plaintext, PURPOSE)
            val rotated = Sealing(crypto) { ringOf("k2", "k1") }
            rotated.open(sealed, PURPOSE).getOrNull() shouldBe plaintext
            rotated.seal(plaintext, PURPOSE) shouldNotBe rotated.seal(plaintext, PURPOSE)
            rotated.open(sealed, "$PURPOSE x").failureOrNull() shouldBe SealingFailure.Broken
        }

        test("tells a key that is gone from a value that was changed") {
            val sealing = Sealing(crypto) { ringOf("k1") }
            val sealed = sealing.seal(plaintext, PURPOSE)
            val other = Sealing(crypto) { ringOf("k2") }
            other.open(sealed, PURPOSE).failureOrNull() shouldBe SealingFailure.UnknownKey
            sealed.toByteArray().indices.forEach { index ->
                sealing.open(sealed.flipped(index), PURPOSE).getOrNull() shouldBe null
            }
        }

        test("is broken when it is cut anywhere") {
            val sealing = Sealing(crypto) { ringOf("k1") }
            val sealed = sealing.seal(plaintext, PURPOSE)
            for (size in 0 until sealed.size) {
                val cut = sealed.substring(startIndex = 0, endIndex = size)
                sealing.open(cut, PURPOSE).failureOrNull() shouldBe SealingFailure.Broken
            }
        }
    }
})
