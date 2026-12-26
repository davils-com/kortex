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

package com.davils.kortex.addon.authservice.internal.key

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.internal.secret.Sealing
import com.davils.krypt.core.SecretBytes
import com.davils.krypt.keyset.kms.KeyManagementService
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.toHexString

internal class SealingKms(private val sealing: Sealing) : KeyManagementService {
    override val keyUri: String get() = "kortex-auth:keys"

    override suspend fun encrypt(plaintext: SecretBytes, associatedData: ByteString): ByteString {
        val revealed = plaintext.reveal { bytes -> ByteString(bytes) }
        return sealing.seal(revealed, purposeOf(associatedData))
    }

    override suspend fun decrypt(ciphertext: ByteString, associatedData: ByteString): SecretBytes? {
        val opened = sealing.open(ciphertext, purposeOf(associatedData)).getOrNull() ?: return null
        return SecretBytes.copyOf(opened.toByteArray())
    }

    private fun purposeOf(associatedData: ByteString): String = "keyset " + associatedData.toHexString()
}
