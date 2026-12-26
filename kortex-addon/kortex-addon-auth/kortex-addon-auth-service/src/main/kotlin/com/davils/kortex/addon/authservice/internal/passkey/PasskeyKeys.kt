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

import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import com.davils.krypt.cose.cbor.Cbor
import com.davils.krypt.cose.cbor.CborBytes
import com.davils.krypt.cose.cbor.CborInteger
import com.davils.krypt.cose.cbor.CborMap
import com.davils.krypt.cose.cbor.CborMode
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.primitive.Crypto
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val TYPE: Long = 1
private const val ALGORITHM: Long = 3
private const val CURVE: Long = -1

internal class PasskeyKeys(crypto: Crypto) {
    private val keys = JsonWebKeys(crypto)

    fun read(encoded: ByteString): PasskeyKey? {
        val map = Cbor.decode(encoded = encoded, mode = CborMode.Relaxed).getOrNull() as? CborMap ?: return null
        val algorithm = PasskeyAlgorithm.entries.firstOrNull { known -> known.fits(map) }
        return algorithm?.let { known -> keyOf(known, map) }
    }

    private fun keyOf(algorithm: PasskeyAlgorithm, map: CborMap): PasskeyKey? {
        val decoded = keys.decode("${JsonObject(membersOf(algorithm, map))}").getOrNull()
        val key = decoded?.let { found -> keys.publicKey(found).getOrNull() }
        return key?.let { found -> PasskeyKey(found, algorithm.signature) }
    }

    private fun PasskeyAlgorithm.fits(map: CborMap): Boolean {
        val isTyped = map[ALGORITHM] == CborInteger.of(id) && map[TYPE] == CborInteger.of(type)
        return isTyped && (curve == null || map[CURVE] == CborInteger.of(curve))
    }

    private fun membersOf(algorithm: PasskeyAlgorithm, map: CborMap): Map<String, JsonPrimitive> {
        val coordinates = algorithm.parameters.mapNotNull { (name, label) ->
            (map[label] as? CborBytes)?.let { found -> name to JsonPrimitive(textOf(found.bytes)) }
        }
        return algorithm.fixed.mapValues { (_, text) -> JsonPrimitive(text) } + coordinates
    }

    private fun textOf(bytes: ByteString): String =
        Base64.encode(bytes = bytes, alphabet = Base64Alphabet.Url, padding = false)
}
