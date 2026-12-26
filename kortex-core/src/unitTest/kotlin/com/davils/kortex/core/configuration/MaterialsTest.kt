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
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.keystore.material.MaterialRead
import com.davils.krypt.keystore.material.MaterialSource
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val NAME: String = "postgres/password"
private const val PHRASE: String = "phrase-for-tests"
private const val INVALID: Byte = -1

private fun materialsOf(read: MaterialRead): Materials =
    Materials(crypto = Crypto(), source = { _, _ -> MaterialRead.Missing }, secrets = { _, _ -> read })

private fun materialsOf(text: String): Materials = materialsOf(MaterialRead.Found(text.encodeToByteString()))

private suspend fun Materials.shown(): String? {
    val secret = secret(NAME).getOrNull()
    return secret?.reveal { characters -> characters.concatToString() }
}

private suspend fun Materials.failure(name: String = NAME): MaterialFailure? = secret(name).failureOrNull()

class MaterialsTest : FunSpec({
    context("a secret text") {
        test("is read without the line break at its end and never shown") {
            listOf(PHRASE, "$PHRASE\n", "$PHRASE\r\n").forEach { text -> materialsOf(text).shown() shouldBe PHRASE }
            materialsOf(" $PHRASE\n\n").shown() shouldBe " $PHRASE\n"
            val outcome = materialsOf(PHRASE).secret(NAME)
            outcome.toString() shouldNotContain PHRASE
        }

        test("is refused when it is empty, too large or no UTF-8") {
            val broken = MaterialRead.Found(ByteString(byteArrayOf(INVALID)))
            val large = "x".repeat(Materials.MAX_SECRET_BYTES)
            listOf(materialsOf(""), materialsOf("\n"), materialsOf(large + "x"), materialsOf(broken))
                .forEach { materials -> materials.failure() shouldBe MaterialFailure.Malformed }
            materialsOf(large).shown() shouldBe large
        }

        test("is missing or unavailable when its source has none, fails or is not named") {
            materialsOf(MaterialRead.Missing).failure() shouldBe MaterialFailure.Missing
            materialsOf(MaterialRead.Unavailable).failure() shouldBe MaterialFailure.Unavailable
            materialsOf(PHRASE).failure(" ") shouldBe MaterialFailure.Missing
            val failing = MaterialSource { _, _ -> error("broken") }
            val materials = Materials(crypto = Crypto(), source = failing)
            materials.failure() shouldBe MaterialFailure.Unavailable
        }
    }
})
