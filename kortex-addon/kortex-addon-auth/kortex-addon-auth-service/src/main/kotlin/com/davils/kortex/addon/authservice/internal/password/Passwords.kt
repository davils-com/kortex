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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kortex.core.configuration.KeyRing
import com.davils.kortex.core.configuration.RingKey
import com.davils.krypt.core.SecretBytes
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.password.PasswordVerification
import kotlinx.io.bytestring.ByteString
import java.nio.CharBuffer
import java.text.Normalizer

private const val LAST_ASCII: Char = '\u007F'

internal class Passwords(
    private val crypto: Crypto,
    private val work: PasswordWork,
    private val peppers: () -> KeyRing,
    private val decoy: StoredPassword,
) {
    suspend fun hash(password: SecretText): StoredPassword? = work.run { hashed(crypto, peppers().current, password) }

    suspend fun check(password: SecretText, stored: StoredPassword?): PasswordCheck? = work.run {
        val ring = peppers()
        val pepper = stored?.let { found -> ring[found.pepper] }
        val expected = stored.takeIf { pepper != null } ?: decoy
        val peppered = peppered(crypto, pepper ?: ring.current, password)
        val verified = peppered.use { text -> crypto.passwords.verify(text, expected.hash) }
        val isCurrent = pepper?.id == ring.current.id
        when (verified) {
            PasswordVerification.Valid -> PasswordCheck.Right.takeIf { isCurrent } ?: PasswordCheck.Outdated
            PasswordVerification.ValidButOutdated -> PasswordCheck.Outdated
            PasswordVerification.Invalid, PasswordVerification.Malformed -> PasswordCheck.Wrong
        }.takeIf { pepper != null } ?: PasswordCheck.Wrong
    }

    companion object {
        suspend fun decoy(crypto: Crypto, pepper: RingKey): StoredPassword {
            val unknown = SecretText.of(Base64.encode(crypto.environment.random.bytes(KeyRing.KEY_BYTES)))
            return unknown.use { text -> hashed(crypto, pepper, text) }
        }

        private suspend fun hashed(crypto: Crypto, pepper: RingKey, password: SecretText): StoredPassword {
            val peppered = peppered(crypto, pepper, password)
            return StoredPassword(hash = peppered.use { text -> crypto.passwords.hash(text) }, pepper = pepper.id)
        }

        private suspend fun peppered(crypto: Crypto, pepper: RingKey, password: SecretText): SecretText {
            val data = normalized(password).use { bytes -> bytes.reveal { revealed -> ByteString(revealed) } }
            val mac = crypto.macs.mac(key = pepper.key, data = data)
            return SecretText.of(Base64.encode(mac))
        }

        private fun normalized(password: SecretText): SecretBytes {
            val isPlain = password.reveal { characters -> characters.all { character -> character <= LAST_ASCII } }
            if (isPlain) return password.utf8()
            val composed = password.reveal { characters ->
                Normalizer.normalize(CharBuffer.wrap(characters), Normalizer.Form.NFC)
            }
            return SecretText.of(composed).use(SecretText::utf8)
        }
    }
}
