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

private const val ALPHABET: String = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
private const val GROUP_BITS: Int = 5

internal object Base32 {
    fun encode(bytes: ByteArray): String {
        val length = (bytes.size * Byte.SIZE_BITS + GROUP_BITS - 1) / GROUP_BITS
        val characters = CharArray(length) { index ->
            val bits = (0..<GROUP_BITS).map { offset -> bitAt(bytes, index * GROUP_BITS + offset) }
            ALPHABET[bits.reduce { number, bit -> number * 2 + bit }]
        }
        return characters.concatToString()
    }

    private fun bitAt(bytes: ByteArray, index: Int): Int {
        val byte = bytes.getOrNull(index / Byte.SIZE_BITS)?.toInt() ?: 0
        val shift = Byte.SIZE_BITS - 1 - index % Byte.SIZE_BITS
        return byte shr shift and 1
    }
}
