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
import com.davils.krypt.core.algorithm.DigestAlgorithm
import com.davils.krypt.cose.cbor.Cbor
import com.davils.krypt.cose.cbor.CborBytes
import com.davils.krypt.cose.cbor.CborMap
import com.davils.krypt.cose.cbor.CborMode
import com.davils.krypt.cose.cbor.CborText
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.primitive.Verification
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val LONGEST_ATTESTATION: Int = 16_384
private const val LONGEST_SIGNATURE: Int = 1_024
private const val LONGEST_DATA: Int = 4_096

internal class PasskeyChecks(private val crypto: Crypto, private val party: RelyingParty) {
    private val keys = PasskeyKeys(crypto)

    suspend fun created(creation: PasskeyCreation, challenge: ByteString): Passkey? {
        val isBounded = creation.attestation.size <= LONGEST_ATTESTATION
        val isAsked = isAsked(clientData = creation.clientData, type = ClientData.CREATE, challenge = challenge)
        val attestation = creation.attestation.takeIf { isBounded && isAsked }
        val data = attestation?.let(::attested)
        val isTrusted = data != null && isTrusted(data)
        return data.takeIf { isTrusted }?.let { found -> passkeyOf(found) }
    }

    private fun attested(attestation: ByteString): AuthenticatorData? {
        val map = Cbor.decode(encoded = attestation, mode = CborMode.Relaxed).getOrNull() as? CborMap
        val data = map?.get(CborText("authData")) as? CborBytes ?: return null
        return AuthenticatorData.of(data.bytes)
    }

    private fun passkeyOf(data: AuthenticatorData): Passkey? {
        val credential = data.credential ?: return null
        val passkey = Passkey(
            credential = credential.id,
            publicKey = credential.publicKey,
            counter = data.counter,
            isBackedUp = data.isBackedUp,
        )
        return passkey.takeIf { keys.read(credential.publicKey) != null }
    }

    suspend fun asserted(passkey: Passkey, assertion: PasskeyAssertion, challenge: ByteString): Passkey? {
        val isAsked = isAsked(clientData = assertion.clientData, type = ClientData.GET, challenge = challenge)
        val isBounded = assertion.authenticatorData.size <= LONGEST_DATA &&
            assertion.signature.size <= LONGEST_SIGNATURE
        val isExpected = isAsked && isBounded && passkey.credential == assertion.credential
        val data = assertion.authenticatorData.takeIf { isExpected }?.let(AuthenticatorData::of) ?: return null
        val isTrusted = isTrusted(data) && isNewer(passkey, data) && isSigned(passkey, assertion)
        val used = Passkey(
            credential = passkey.credential,
            publicKey = passkey.publicKey,
            counter = data.counter,
            isBackedUp = data.isBackedUp,
        )
        return used.takeIf { isTrusted }
    }

    private fun isAsked(clientData: ByteString, type: String, challenge: ByteString): Boolean {
        val client = ClientData.of(clientData) ?: return false
        return client.matches(type = type, challenge = challenge, origins = party.origins)
    }

    private suspend fun isTrusted(data: AuthenticatorData): Boolean {
        val expected = crypto.digests.digest(party.id.encodeToByteString(), DigestAlgorithm.Sha256)
        val isVerified = data.isUserVerified || !party.isUserVerificationRequired
        return data.party == expected && data.isUserPresent && isVerified
    }

    private fun isNewer(passkey: Passkey, data: AuthenticatorData): Boolean {
        val isCounted = passkey.counter > 0 || data.counter > 0
        return !isCounted || data.counter > passkey.counter
    }

    private suspend fun isSigned(passkey: Passkey, assertion: PasskeyAssertion): Boolean {
        val digest = crypto.digests.digest(assertion.clientData, DigestAlgorithm.Sha256)
        val signed = ByteString(assertion.authenticatorData.toByteArray() + digest.toByteArray())
        val known = keys.read(passkey.publicKey) ?: return false
        val verified = crypto.signatures.verify(
            key = known.key,
            data = signed,
            signature = assertion.signature,
            algorithm = known.algorithm,
        )
        return verified == Verification.Valid
    }
}
