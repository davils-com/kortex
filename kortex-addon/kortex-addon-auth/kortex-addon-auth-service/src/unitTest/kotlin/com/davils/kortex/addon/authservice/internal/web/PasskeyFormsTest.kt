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
import com.davils.kortex.addon.authservice.api.model.AuthMethod
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyAssertion
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyAssertionResponse
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyCreation
import com.davils.kortex.addon.authservice.api.model.AuthPasskeyCreationResponse
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.PresentedFactor
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyRequest
import com.davils.kortex.addon.authservice.internal.passkey.RelyingParty
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.io.bytestring.ByteString

private const val GOOD: String = "AAAA"
private const val BROKEN: String = "A"
private const val CODE: String = "123456"
private const val SIGNATURE: Int = 3
private const val USER: Int = 4
private const val FIELDS: Int = 5

private fun textOf(index: Int, broken: Int): String = BROKEN.takeIf { index == broken } ?: GOOD

private fun assertion(broken: Int = -1, user: String? = GOOD): AuthPasskeyAssertion = AuthPasskeyAssertion(
    id = textOf(index = 0, broken = broken),
    response = AuthPasskeyAssertionResponse(
        clientDataJson = textOf(index = 1, broken = broken),
        authenticatorData = textOf(index = 2, broken = broken),
        signature = textOf(index = SIGNATURE, broken = broken),
        userHandle = user?.let { textOf(index = USER, broken = broken) },
    ),
)

private fun request(
    method: String? = null,
    code: String? = null,
    passkey: AuthPasskeyAssertion? = null,
): AuthFactorRequest =
    AuthFactorRequest(attempt = GOOD, method = method?.let(::AuthMethod), code = code, passkey = passkey)

class PasskeyFormsTest : FunSpec({
    context("the answer of a passkey") {
        test("is read whole or not at all") {
            PasskeyForms.assertionOf(assertion())?.credential shouldBe Wire.bytes(GOOD)
            PasskeyForms.assertionOf(assertion())?.user shouldBe Wire.bytes(GOOD)
            PasskeyForms.assertionOf(assertion(user = null))?.user shouldBe null
            repeat(FIELDS) { index -> PasskeyForms.assertionOf(assertion(broken = index)) shouldBe null }
        }

        test("is read the same way when it is made") {
            fun creation(client: String, attestation: String): AuthPasskeyCreation = AuthPasskeyCreation(
                id = GOOD,
                response = AuthPasskeyCreationResponse(clientDataJson = client, attestationObject = attestation),
            )
            PasskeyForms.creationOf(creation(client = GOOD, attestation = GOOD))?.clientData shouldBe Wire.bytes(GOOD)
            PasskeyForms.creationOf(creation(client = BROKEN, attestation = GOOD)) shouldBe null
            PasskeyForms.creationOf(creation(client = GOOD, attestation = BROKEN)) shouldBe null
        }
    }

    context("the request for a passkey") {
        test("demands to know the user where the tenant does") {
            mapOf(true to "required", false to "preferred").forEach { (isRequired, told) ->
                val party = RelyingParty(
                    id = "example.org",
                    name = "Example",
                    origins = emptySet(),
                    isUserVerificationRequired = isRequired,
                )
                val request = PasskeyRequest(challenge = ByteString(), credentials = emptyList())
                PasskeyForms(LoginRules(party)).requested(request).userVerification shouldBe told
            }
        }
    }

    context("a second factor") {
        test("is a code or a passkey, never both and never a password") {
            val code = PasskeyForms.factorOf(request(method = "totp", code = CODE))
            code.shouldBeInstanceOf<PresentedFactor.Code>().method shouldBe Method.Totp
            PasskeyForms.factorOf(request(passkey = assertion())).shouldBeInstanceOf<PresentedFactor.Key>()
            listOf(
                request(),
                request(method = "totp"),
                request(code = CODE),
                request(method = "password", code = CODE),
                request(method = "smoke", code = CODE),
                request(method = "totp", code = CODE, passkey = assertion()),
                request(passkey = assertion(broken = 0)),
            ).forEach { sent -> PasskeyForms.factorOf(sent) shouldBe null }
        }
    }
})
