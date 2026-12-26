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

package com.davils.kortex.addon.authservice.internal.passkey

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val ORIGIN: String = "https://example.org"
private const val LONG: Int = 5_000
private val challenge: ByteString = ByteString(0, 0, 0)

private fun isAccepted(json: String): Boolean {
    val client = ClientData.of(json.encodeToByteString())
    return client?.matches(type = ClientData.GET, challenge = challenge, origins = setOf(ORIGIN)) == true
}

private fun described(type: String = "webauthn.get", asked: String = "AAAA", from: String = ORIGIN, more: String = "") =
    """{"type":"$type","challenge":"$asked","origin":"$from"$more}"""

class ClientDataTest : FunSpec({
    context("what the browser says about a call") {
        test("counts for its own type, challenge and page alone") {
            isAccepted(described()) shouldBe true
            isAccepted(described(more = ""","crossOrigin":false""")) shouldBe true
            listOf(
                described(type = "webauthn.create"),
                described(asked = "AAAB"),
                described(from = "https://example.com"),
                described(more = ""","crossOrigin":true"""),
                described(more = ""","crossOrigin":"false""""),
                described(more = ""","crossOrigin":null"""),
                described(more = ""","crossOrigin":{}"""),
                """{"type":"webauthn.get","challenge":"AAAA"}""",
                """{"type":"webauthn.get","challenge":"AAAA","origin":["$ORIGIN"]}""",
                """{"type":7,"challenge":"AAAA","origin":"$ORIGIN"}""",
            ).forEach { json -> isAccepted(json) shouldBe false }
        }

        test("is nothing when it is no object or too long") {
            listOf("", "{", "[]", described(more = ""","a":"${"a".repeat(LONG)}"""")).forEach { json ->
                isAccepted(json) shouldBe false
            }
        }
    }
})
