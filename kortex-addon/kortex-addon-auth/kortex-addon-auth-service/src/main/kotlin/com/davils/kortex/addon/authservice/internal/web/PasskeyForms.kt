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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.kortex.addon.authservice.api.model.AuthFactorRequest
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyAssertion
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyCreation
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyCreationOptions
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyDescriptor
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyOffer
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyParameter
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyParty
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyRequestOptions
import com.davils.kortex.addon.authservice.api.model.AuthPasskeySelection
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyUser
import com.davils.kortex.addon.authservice.internal.enrollment.EnrollmentResult
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.PresentedFactor
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyAlgorithm
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyAssertion
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyCreation
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyRequest
import com.davils.kortex.addon.authservice.internal.passkey.RelyingParty
import kotlinx.io.bytestring.ByteString

internal class PasskeyForms(private val rules: LoginRules) {
    private val party: RelyingParty = rules.party
    private val verification: String
        get() = "required".takeIf { party.isUserVerificationRequired } ?: "preferred"

    fun requested(request: PasskeyRequest): AuthPasskeyRequestOptions = AuthPasskeyRequestOptions(
        challenge = Wire.text(request.challenge),
        rpId = party.id,
        allowCredentials = request.credentials.map(::describe),
        userVerification = verification,
        timeout = rules.attemptLifetime.inWholeMilliseconds,
    )

    fun offered(offer: EnrollmentResult.PasskeyOffered): AuthPasskeyOffer {
        val options = AuthPasskeyCreationOptions(
            rp = AuthPasskeyParty(id = party.id, name = party.name),
            user = AuthPasskeyUser(id = Wire.text(offer.user), name = offer.name, displayName = offer.name),
            challenge = Wire.text(offer.request.challenge),
            pubKeyCredParams = PasskeyAlgorithm.entries.map { algorithm ->
                AuthPasskeyParameter(type = TYPE, alg = algorithm.id)
            },
            timeout = rules.attemptLifetime.inWholeMilliseconds,
            excludeCredentials = offer.request.credentials.map(::describe),
            authenticatorSelection = AuthPasskeySelection(
                residentKey = "required",
                requireResidentKey = true,
                userVerification = verification,
            ),
            attestation = "none",
        )
        return AuthPasskeyOffer(offer = Wire.shown(offer.token), options = options, expiresAt = offer.expiresAt)
    }

    private fun describe(credential: ByteString): AuthPasskeyDescriptor =
        AuthPasskeyDescriptor(id = Wire.text(credential), type = TYPE)

    companion object {
        private const val TYPE: String = "public-key"
        private val typed: Set<Method> = setOf(Method.Totp, Method.Recovery)

        fun assertionOf(sent: AuthPasskeyAssertion): PasskeyAssertion? {
            val response = sent.response
            val needed = listOf(sent.id, response.clientDataJson, response.authenticatorData, response.signature)
            val (credential, client, authenticator, signature) = needed.map(Wire::bytes)
            val user = response.userHandle?.let(Wire::bytes)
            val isUserRead = response.userHandle.isNullOrEmpty() == (user == null)
            if (credential == null || client == null || authenticator == null) return null
            return signature?.takeIf { isUserRead }?.let { signed ->
                PasskeyAssertion(
                    credential = credential,
                    clientData = client,
                    authenticatorData = authenticator,
                    signature = signed,
                    user = user,
                )
            }
        }

        fun creationOf(sent: AuthPasskeyCreation): PasskeyCreation? {
            val client = Wire.bytes(sent.response.clientDataJson)
            val attestation = Wire.bytes(sent.response.attestationObject)
            if (client == null || attestation == null) return null
            return PasskeyCreation(clientData = client, attestation = attestation)
        }

        private fun codeOf(method: Method?, code: String): PresentedFactor? =
            method?.let { typed -> PresentedFactor.Code(typed, code) }

        fun factorOf(sent: AuthFactorRequest): PresentedFactor? {
            val method = sent.method?.let(Wire::methodOf)
            val sign = sent.passkey?.takeIf { sent.code == null }?.let(::assertionOf)
            val key = sign?.let { assertion -> PresentedFactor.Key(assertion) }
            val isTyped = method != null && method in typed && sent.passkey == null
            return key ?: sent.code?.takeIf { isTyped }?.let { code -> codeOf(method, code) }
        }
    }
}
