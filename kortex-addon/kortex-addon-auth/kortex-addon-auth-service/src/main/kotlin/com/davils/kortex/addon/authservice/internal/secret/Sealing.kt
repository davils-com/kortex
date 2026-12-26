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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.KeyRing
import com.davils.kortex.core.configuration.RingKey
import com.davils.krypt.core.algorithm.AeadAlgorithm
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.cipher.SealedBox
import com.davils.krypt.primitive.key.SecretKey
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.buildByteString

private const val VERSION: Byte = 1
private const val SALT_BYTES: Int = 32
private const val HEADER_BYTES: Int = 2
private const val LABEL: String = "kortex auth seal v1 "
private val ALGORITHM: AeadAlgorithm = AeadAlgorithm.Aes256Gcm

internal class Sealing(private val crypto: Crypto, private val keys: () -> KeyRing) {
    suspend fun seal(plaintext: ByteString, purpose: String): ByteString {
        val key = keys().current
        val salt = ByteString(crypto.environment.random.bytes(SALT_BYTES))
        val id = key.id.encodeToByteArray()
        val header = buildByteString {
            append(VERSION)
            append(id.size.toByte())
            append(id)
            append(salt.toByteArray())
        }
        val derived = derived(key = key, salt = salt, purpose = purpose)
        val box = crypto.aead.seal(key = derived, plaintext = plaintext, associatedData = header, algorithm = ALGORITHM)
        derived.destroy()
        return buildByteString {
            append(header.toByteArray())
            append(box.encoded.toByteArray())
        }
    }

    suspend fun open(sealed: ByteString, purpose: String): Outcome<ByteString, SealingFailure> {
        val idEnd = idEndOf(sealed)
        val headerEnd = idEnd + SALT_BYTES
        val isWhole = idEnd > HEADER_BYTES && sealed.size > headerEnd
        if (!isWhole) return Outcome.Failure(SealingFailure.Broken)
        val id = sealed.substring(startIndex = HEADER_BYTES, endIndex = idEnd).toByteArray()
        val key = keys()[id.decodeToString()]
        val opened = key?.let { found -> opened(sealed = sealed, key = found, idEnd = idEnd, purpose = purpose) }
        val failure = SealingFailure.UnknownKey.takeIf { key == null } ?: SealingFailure.Broken
        return opened?.let { plaintext -> Outcome.Success(plaintext) } ?: Outcome.Failure(failure)
    }

    private fun idEndOf(sealed: ByteString): Int {
        val isVersioned = sealed.size > HEADER_BYTES && sealed[0] == VERSION
        if (!isVersioned) return 0
        return HEADER_BYTES + sealed[1]
    }

    private suspend fun opened(sealed: ByteString, key: RingKey, idEnd: Int, purpose: String): ByteString? {
        val headerEnd = idEnd + SALT_BYTES
        val box = SealedBox.decodeOrNull(sealed.substring(headerEnd), ALGORITHM)
        val salt = sealed.substring(startIndex = idEnd, endIndex = headerEnd)
        val derived = derived(key = key, salt = salt, purpose = purpose)
        val opened = box?.let { found ->
            val header = sealed.substring(startIndex = 0, endIndex = headerEnd)
            crypto.aead.open(key = derived, box = found, associatedData = header, algorithm = ALGORITHM)
        }
        derived.destroy()
        return opened
    }

    private suspend fun derived(key: RingKey, salt: ByteString, purpose: String): SecretKey {
        val info = ByteString((LABEL + purpose).encodeToByteArray())
        return key.key.export().use { secret ->
            val bytes = crypto.derivations.hkdf(
                inputKey = secret,
                salt = salt,
                info = info,
                length = ALGORITHM.keyBytes,
            )
            bytes.use(SecretKey::of)
        }
    }
}
