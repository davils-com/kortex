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

package com.davils.kortex.addon.config.internal

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

private const val ONE: String = """{"a":1}"""
private const val EMPTY: String = """{"a":{}}"""

private infix fun String.then(current: String): SectionChange =
    SectionChange.between(started = json(this), current = json(current))

class SectionChangeTest : FunSpec({
    context("what changed in a section") {
        test("is empty for the same values and for a value that stays without one") {
            ("""{"a":1,"b":null}""" then ONE).isEmpty shouldBe true
            ("{}" then """{"b":null}""").isEmpty shouldBe true
        }

        test("holds the changed values only, also below another one") {
            val found = """{"a":1,"b":{"c":1,"d":2}}""" then """{"a":1,"b":{"c":3,"d":2},"e":[1]}"""
            found.patch shouldBe json("""{"b":{"c":3},"e":[1]}""")
            found.isWhole shouldBe true
            found.keys shouldBe listOf("b", "e")
        }

        test("is not whole when a value was removed, which a merge patch cannot express") {
            (ONE then "{}").isWhole shouldBe false
            (ONE then """{"a":null}""").isWhole shouldBe false
            ("""{"a":{"b":1}}""" then EMPTY).isWhole shouldBe false
        }

        test("replaces a value by one of another kind") {
            (ONE then EMPTY).patch shouldBe json(EMPTY)
            ("""{"a":{"b":1}}""" then ONE).patch shouldBe json(ONE)
        }
    }
})
