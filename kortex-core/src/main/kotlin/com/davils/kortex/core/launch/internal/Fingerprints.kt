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

package com.davils.kortex.core.launch.internal

import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.encodeToByteString

private const val PREFIX: String = "sha256:"
private const val BYTE: Int = 0xFF
private const val HEX: Int = 16
private const val DIGITS: Int = 2

internal suspend fun fingerprintOf(crypto: Crypto, opened: List<Opened<*, *>>): String {
    val sorted = opened.sortedBy(Opened<*, *>::id)
    val text = sorted.joinToString(separator = LINE) { section -> section.id + LINE + section.text }
    val digest = crypto.digests.digest(text.encodeToByteString(), DigestAlgorithm.Sha256)
    val hex = digest.toByteArray().joinToString(separator = "") { byte -> hexOf(byte) }
    return PREFIX + hex
}

private fun hexOf(byte: Byte): String {
    val value = byte.toInt() and BYTE
    return value.toString(HEX).padStart(DIGITS, '0')
}
