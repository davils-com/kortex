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

package com.davils.kortex.example.people

import com.davils.krypt.core.SecretBytes
import com.davils.krypt.core.algorithm.MacAlgorithm
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.SecretKey
import kotlinx.io.bytestring.ByteString
import java.math.BigInteger
import java.nio.ByteBuffer
import kotlin.time.Instant

private const val ALPHABET: String = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"
private const val SYMBOL_BITS: Int = 5
private const val DIGITS: Int = 6
private const val MODULUS: Int = 1_000_000
private const val PERIOD_SECONDS: Long = 30
private const val OFFSET_MASK: Int = 0x0F
private const val SIGN_MASK: Int = 0x7FFFFFFF

internal class AuthenticatorApp(private val crypto: Crypto) {
    suspend fun codeOf(secret: String, now: Instant): String {
        val counter = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(now.epochSeconds / PERIOD_SECONDS)
        val key = SecretKey.of(SecretBytes.copyOf(bytesOf(secret)))
        val data = ByteString(counter.array())
        val mac = crypto.macs.mac(key = key, data = data, algorithm = MacAlgorithm.HmacSha256).toByteArray()
        key.destroy()
        val offset = mac.last().toInt() and OFFSET_MASK
        val truncated = ByteBuffer.wrap(mac).getInt(offset) and SIGN_MASK
        val code = truncated % MODULUS
        return code.toString().padStart(DIGITS, '0')
    }

    override fun toString(): String = "AuthenticatorApp"

    private fun bytesOf(secret: String): ByteArray {
        val symbols = secret.trimEnd('=')
        val number = symbols.fold(BigInteger.ONE) { sum, symbol ->
            sum.shiftLeft(SYMBOL_BITS) + BigInteger.valueOf(ALPHABET.indexOf(symbol).toLong())
        }
        val size = symbols.length * SYMBOL_BITS / Byte.SIZE_BITS
        val spare = symbols.length * SYMBOL_BITS % Byte.SIZE_BITS
        val bytes = number.shiftRight(spare).toByteArray()
        return bytes.copyOfRange(fromIndex = bytes.size - size, toIndex = bytes.size)
    }
}
