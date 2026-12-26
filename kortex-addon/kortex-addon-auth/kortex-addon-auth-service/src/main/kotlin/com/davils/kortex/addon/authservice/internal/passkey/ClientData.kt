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

import com.davils.kore.core.failure.isolated
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val LONGEST: Int = 4_096

internal class ClientData private constructor(private val members: JsonObject) {
    fun matches(type: String, challenge: ByteString, origins: Set<String>): Boolean {
        val expected = Base64.encode(bytes = challenge, alphabet = Base64Alphabet.Url, padding = false)
        val crossing = members["crossOrigin"]
        val isEmbedded = crossing != null && crossing != JsonPrimitive(false)
        val isExpected = text("type") == type && text("challenge") == expected
        return isExpected && !isEmbedded && text("origin") in origins
    }

    private fun text(name: String): String? {
        val member = members[name] as? JsonPrimitive
        return member?.takeIf(JsonPrimitive::isString)?.content
    }

    companion object {
        const val CREATE: String = "webauthn.create"
        const val GET: String = "webauthn.get"

        fun of(bytes: ByteString): ClientData? {
            val parsed = bytes.takeIf { found -> found.size <= LONGEST }?.let { found ->
                isolated { Json.parseToJsonElement(found.decodeToString()) }
            }
            return (parsed?.getOrNull() as? JsonObject)?.let(::ClientData)
        }
    }
}
