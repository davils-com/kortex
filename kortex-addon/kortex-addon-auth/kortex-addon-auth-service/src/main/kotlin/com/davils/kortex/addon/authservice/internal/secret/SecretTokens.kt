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

import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.ByteString

private const val TOKEN_BYTES: Int = 32

internal class SecretTokens(private val crypto: Crypto) {
    fun next(): SecretText {
        val bytes = crypto.environment.random.bytes(TOKEN_BYTES)
        val text = Base64.encode(bytes = bytes, alphabet = Base64Alphabet.Url, padding = false)
        bytes.fill(0)
        return SecretText.of(text)
    }

    suspend fun digestOrNull(token: SecretText): ByteString? {
        if (token.length != LENGTH) return null
        return digestOf(token)
    }

    suspend fun digestOf(token: SecretText): ByteString {
        val data = token.utf8().use { bytes -> bytes.reveal { revealed -> ByteString(revealed) } }
        return crypto.digests.digest(data = data, algorithm = DigestAlgorithm.Sha256)
    }

    companion object {
        const val LENGTH: Int = 43
    }
}
