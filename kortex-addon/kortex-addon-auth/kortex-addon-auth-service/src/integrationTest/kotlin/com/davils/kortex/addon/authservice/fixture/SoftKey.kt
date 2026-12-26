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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kortex.addon.authservice.internal.passkey.PasskeyAssertion
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyCreation
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.core.algorithm.SignatureAlgorithm
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.key.KeyPair
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.uuid.Uuid

private const val VERIFIED: Int = 0x05
private const val ATTESTED: Int = 0x45
private const val ID_BYTES: Int = 16
private const val KEY_HEAD: String = "a50102032620012158"
private const val COORDINATE: String = "20"
private const val SECOND: String = "225820"
private const val ATTESTATION_HEAD: String = "a363666d74646e6f6e656761747453746d74a06861757468446174615858"

internal class SoftKey private constructor(private val crypto: Crypto, private val pair: KeyPair) {
    val credential: ByteString = ByteString(crypto.environment.random.bytes(ID_BYTES))
    private var uses: Int = 0

    suspend fun create(challenge: ByteString, origin: String = ORIGIN): PasskeyCreation {
        val key = JsonWebKeys(crypto).of(pair.publicKey)
        val out = ByteArrayOutputStream()
        out.write(head(flags = ATTESTED, counter = 0))
        out.write(ByteArray(ID_BYTES))
        out.write(byteArrayOf(0, ID_BYTES.toByte()))
        out.write(credential.toByteArray())
        out.write((KEY_HEAD + COORDINATE).hexToByteArray())
        out.write(checkNotNull(key.parameter("x")).toByteArray())
        out.write(SECOND.hexToByteArray())
        out.write(checkNotNull(key.parameter("y")).toByteArray())
        val data = out.toByteArray()
        val length = byteArrayOf(data.size.toByte())
        val attestation = ATTESTATION_HEAD.dropLast(2).hexToByteArray() + length + data
        return PasskeyCreation(
            clientData = clientData("webauthn.create", challenge, origin),
            attestation = ByteString(attestation),
        )
    }

    suspend fun sign(challenge: ByteString, user: Uuid? = null, origin: String = ORIGIN): PasskeyAssertion {
        uses += 1
        val data = head(flags = VERIFIED, counter = uses)
        val client = clientData("webauthn.get", challenge, origin)
        val digest = crypto.digests.digest(client, DigestAlgorithm.Sha256)
        return PasskeyAssertion(
            credential = credential,
            clientData = client,
            authenticatorData = ByteString(data),
            signature = crypto.signatures.sign(
                key = pair.privateKey,
                data = ByteString(data + digest.toByteArray()),
                algorithm = SignatureAlgorithm.EcdsaSha256,
            ),
            user = user?.let { account -> ByteString(account.toByteArray()) },
        )
    }

    private suspend fun head(flags: Int, counter: Int): ByteArray {
        val party = crypto.digests.digest(PARTY.encodeToByteString(), DigestAlgorithm.Sha256)
        val rest = ByteBuffer.allocate(1 + Int.SIZE_BYTES).put(flags.toByte())
        rest.putInt(counter)
        return party.toByteArray() + rest.array()
    }

    private fun clientData(type: String, challenge: ByteString, origin: String): ByteString {
        val text = Base64.encode(bytes = challenge, alphabet = Base64Alphabet.Url, padding = false)
        return """{"type":"$type","challenge":"$text","origin":"$origin","crossOrigin":false}""".encodeToByteString()
    }

    companion object {
        const val PARTY: String = "example.org"
        const val ORIGIN: String = "https://example.org"

        suspend fun generate(crypto: Crypto): SoftKey = SoftKey(crypto, crypto.keys.generate(KeyType.P256))
    }
}
