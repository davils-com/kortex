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

import com.davils.kortex.core.configuration.RingKey
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.ByteString

private const val ALPHABET: String = "0123456789abcdefghjkmnpqrstvwxyz"
private const val INDEX_MASK: Int = 0x1F
private const val GROUP: Int = 5
private const val GROUPS: Int = 3
private const val LENGTH: Int = GROUP * GROUPS
private const val LONGEST_INPUT: Int = 64
private val MISREAD: Map<Char, Char> = mapOf('o' to '0', 'i' to '1', 'l' to '1')
private const val LABEL: String = "kortex auth recovery v1 "

internal class RecoveryCodes(private val crypto: Crypto) {
    fun next(count: Int): List<String> = List(count) {
        val random = crypto.environment.random.bytes(LENGTH)
        val characters = random.map { byte -> ALPHABET[byte.toInt() and INDEX_MASK] }
        val groups = characters.chunked(GROUP)
        groups.joinToString("-") { group -> group.joinToString("") }
    }

    suspend fun digestOrNull(code: String, account: String, pepper: RingKey): ByteString? {
        val normalized = code.takeIf { text -> text.length <= LONGEST_INPUT }?.let(::normalized) ?: return null
        val data = ByteString((LABEL + account + normalized).encodeToByteArray())
        return crypto.macs.mac(key = pepper.key, data = data)
    }

    private fun normalized(code: String): String? {
        val typed = code.lowercase().filter { character -> character != '-' && !character.isWhitespace() }
        val read = typed.map { character -> MISREAD[character] ?: character }
        return read.joinToString("").takeIf { text -> text.length == LENGTH && text.all(ALPHABET::contains) }
    }
}
