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

package com.davils.kortex.core.configuration

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import com.davils.krypt.keystore.material.MaterialFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain

private const val OTHER: Int = 7

private fun encoded(filler: Int, size: Int = KeyRing.KEY_BYTES): String {
    val bytes = ByteArray(size) { filler.toByte() }
    return Base64.encode(bytes = bytes, alphabet = Base64Alphabet.Url, padding = false)
}

private fun ringOf(lines: List<String>): KeyRing? {
    val text = SecretText.of(lines.joinToString("\n"))
    return KeyRing.parse(text).getOrNull()
}

private fun ringOf(vararg lines: String): KeyRing? = ringOf(lines.asList())

class KeyRingTest : FunSpec({
    context("a key ring") {
        test("protects with its first key and still knows the others") {
            val ring = ringOf("new ${encoded(1)}", "old ${encoded(2)}").shouldNotBeNull()
            ring.current.id shouldBe "new"
            ring.ids shouldBe listOf("new", "old")
            ring["old"].shouldNotBeNull().key.bits shouldBe KeyRing.KEY_BYTES * Byte.SIZE_BITS
            ring["gone"] shouldBe null
        }

        test("equals a ring with the same keys in the same order") {
            val first = "a ${encoded(1)}"
            val second = "b ${encoded(2)}"
            val ring = ringOf(first, second)
            ring shouldBe ringOf(first, second)
            ring.hashCode() shouldBe ringOf(first, second).hashCode()
            val replaced = ringOf(first, "b ${encoded(OTHER)}")
            val renamed = ringOf(first, "c ${encoded(2)}")
            listOf(ringOf(second, first), ringOf(first), replaced, renamed).forEach { other -> ring shouldNotBe other }
            ring.shouldNotBeNull().equals("a") shouldBe false
            ring.current.equals("a") shouldBe false
        }

        test("shows its ids and never a key") {
            val ring = ringOf("a ${encoded(1)}").shouldNotBeNull()
            ring.toString() shouldBe "KeyRing([a])"
            ring.current.toString() shouldBe "RingKey(a)"
            ring.toString() shouldNotContain encoded(1)
        }

        test("is refused when a line is no key, an id appears twice or there are too many") {
            val many = List(KeyRing.MAX_KEYS + 1) { index -> "k$index ${encoded(index)}" }
            val largest = ringOf(many.dropLast(1)).shouldNotBeNull()
            largest.ids.size shouldBe KeyRing.MAX_KEYS
            listOf(
                "",
                encoded(1),
                "A ${encoded(1)}",
                "a  ${encoded(1)}",
                "a ${encoded(1)}=",
                "a ${encoded(1)} b",
                "a ${encoded(filler = 1, size = KeyRing.KEY_BYTES - 1)}",
                "a ${encoded(filler = 1, size = KeyRing.KEY_BYTES + 1)}",
                "a ${encoded(1)}\n",
                "a ${encoded(1)}\na ${encoded(2)}",
                many.joinToString("\n"),
            ).forEach { text -> KeyRing.parse(SecretText.of(text)).failureOrNull() shouldBe MaterialFailure.Malformed }
        }
    }
})
