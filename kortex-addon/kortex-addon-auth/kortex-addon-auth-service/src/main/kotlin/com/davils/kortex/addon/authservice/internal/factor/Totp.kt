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

import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.krypt.core.ConstantTime
import com.davils.krypt.core.SecretBytes
import com.davils.krypt.core.algorithm.MacAlgorithm
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.SecretKey
import kotlinx.io.bytestring.ByteString
import java.nio.ByteBuffer
import kotlin.time.Instant

private const val DIGITS: Int = 6
private const val MODULUS: Int = 1_000_000
private const val PERIOD_SECONDS: Long = 30
private const val DRIFT_STEPS: Long = 1
private const val OFFSET_MASK: Int = 0x0F
private const val SIGN_MASK: Int = 0x7FFFFFFF

internal class Totp(private val crypto: Crypto, private val digest: TotpDigest) {
    suspend fun matchingStep(key: SecretBytes, code: String, now: Instant, lastStep: Long?): Long? {
        val current = stepAt(now)
        val presented = code.encodeToByteArray()
        var matching: Long? = null
        for (step in current - DRIFT_STEPS..current + DRIFT_STEPS) {
            val expected = codeAt(key, step).encodeToByteArray()
            if (ConstantTime.equals(first = expected, second = presented)) matching = step
        }
        return matching?.takeIf { step -> lastStep == null || step > lastStep }
    }

    suspend fun codeAt(key: SecretBytes, step: Long): String {
        val counter = ByteBuffer.allocate(Long.SIZE_BYTES).putLong(step)
        val mac = macOf(key, counter.array())
        val offset = mac.last().toInt() and OFFSET_MASK
        val truncated = ByteBuffer.wrap(mac).getInt(offset) and SIGN_MASK
        val code = truncated % MODULUS
        return code.toString().padStart(DIGITS, '0')
    }

    fun stepAt(now: Instant): Long = now.epochSeconds / PERIOD_SECONDS

    private suspend fun macOf(key: SecretBytes, counter: ByteArray): ByteArray = when (digest) {
        TotpDigest.Sha1 -> HmacSha1.mac(key, counter)
        TotpDigest.Sha256 -> sha256(key, counter)
    }

    private suspend fun sha256(key: SecretBytes, counter: ByteArray): ByteArray {
        val secret = SecretKey.of(key)
        val mac = crypto.macs.mac(key = secret, data = ByteString(counter), algorithm = MacAlgorithm.HmacSha256)
        secret.destroy()
        return mac.toByteArray()
    }
}
