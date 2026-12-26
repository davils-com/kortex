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

package com.davils.kortex.addon.authservice.internal.passkey.fixture

import com.davils.kortex.addon.authservice.internal.passkey.PasskeyAssertion
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyCreation
import com.davils.kortex.addon.authservice.internal.passkey.RelyingParty
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.io.bytestring.hexToByteString
import java.util.Properties

internal class Vector(private val name: String) {
    val created: ByteString = bytes("challenge.create")
    val asserted: ByteString = bytes("challenge.get")
    val credential: ByteString = bytes("credential")
    val creation: PasskeyCreation = PasskeyCreation(
        clientData = text("client.create").encodeToByteString(),
        attestation = bytes("attestation"),
    )

    fun assertion(
        clientData: String = text("client.get"),
        data: ByteString = bytes("data"),
        signature: ByteString = bytes("signature"),
        credential: ByteString = this.credential,
    ): PasskeyAssertion = PasskeyAssertion(
        credential = credential,
        clientData = clientData.encodeToByteString(),
        authenticatorData = data,
        signature = signature,
    )

    fun text(part: String): String = checkNotNull(properties.getProperty("$name.$part")) { "$name has no $part" }

    fun bytes(part: String): ByteString = text(part).hexToByteString()

    companion object {
        val party: RelyingParty = RelyingParty(
            id = "example.org",
            name = "Example",
            origins = setOf("https://example.org"),
            isUserVerificationRequired = false,
        )

        private val properties: Properties = Properties().apply {
            Vector::class.java.getResourceAsStream("/webauthn.properties").use(::load)
        }
    }
}
