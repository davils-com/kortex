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

import com.davils.kortex.addon.authservice.internal.passkey.fixture.Vector
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.hexToByteString
import kotlinx.io.bytestring.toHexString
import kotlin.experimental.xor

private const val FLAGS_AT: Int = 32
private const val COUNTER_AT: Int = 36
private const val LENGTH_AT: Int = 53
private const val LONGEST_ATTESTATION: Int = 16_384
private const val AUTH_DATA: String = "686175746844617461"
private const val PRESENT: Byte = 0x01
private const val COUNTER: Long = 7

private val vectors: List<Vector> = listOf("es256", "rs256", "ed25519").map(::Vector)
private val vector: Vector = vectors.first()

private fun checks(party: RelyingParty = Vector.party): PasskeyChecks = PasskeyChecks(Crypto(), party)

private suspend fun Vector.passkey(): Passkey {
    val passkey = checks().created(creation, created)
    return passkey.shouldNotBeNull()
}

private fun ByteString.first(size: Int): ByteString = substring(startIndex = 0, endIndex = size)

private fun ByteString.flipped(index: Int, bits: Byte = PRESENT): ByteString {
    val bytes = toByteArray()
    bytes[index] = bytes[index] xor bits
    return ByteString(bytes)
}

private fun party(id: String = Vector.party.id, origin: String = "https://example.org", isVerified: Boolean = false) =
    RelyingParty(id = id, name = "Example", origins = setOf(origin), isUserVerificationRequired = isVerified)

class PasskeyChecksTest : FunSpec({
    context("the examples of the standard") {
        test("are accepted with every kind of key") {
            vectors.forEach { found ->
                val passkey = found.passkey()
                passkey.credential shouldBe found.credential
                val used = checks().asserted(passkey, found.assertion(), found.asserted)
                used.shouldNotBeNull().counter shouldBe 0
            }
        }

        test("are refused inside a page of another site") {
            val embedded = Vector("embedded")
            checks().created(embedded.creation, embedded.created) shouldBe null
        }
    }

    context("a new passkey") {
        test("is refused for another challenge, origin, site or without the user") {
            checks().created(vector.creation, vector.asserted) shouldBe null
            checks(party(origin = "https://evil.example")).created(vector.creation, vector.created) shouldBe null
            checks(party(id = "example.com")).created(vector.creation, vector.created) shouldBe null
            checks(party(isVerified = true)).created(vector.creation, vector.created) shouldBe null
        }

        test("is refused when it is cut off anywhere") {
            val (client, attestation) = with(vector.creation) { clientData to attestation }
            repeat(attestation.size) { size ->
                val cut = PasskeyCreation(clientData = client, attestation = attestation.first(size))
                checks().created(cut, vector.created) shouldBe null
            }
        }

        test("is refused when its authenticator data is cut off or has more at its end") {
            val data = vector.creation.attestation.substring(vector.creation.attestation.size - DATA_BYTES)
            AuthenticatorData.of(data)?.credential?.id shouldBe vector.credential
            repeat(DATA_BYTES) { size -> AuthenticatorData.of(data.first(size)) shouldBe null }
            AuthenticatorData.of(ByteString(data.toByteArray() + 0)) shouldBe null
        }
    }

    context("a statement about a new passkey") {
        test("is refused when it is too long, says nothing or names no key") {
            val client = vector.creation.clientData
            val hex = vector.creation.attestation.toHexString()
            val data = vector.bytes("data").toHexString()
            val statements = listOf(
                ByteString(ByteArray(LONGEST_ATTESTATION + 1)),
                "a0".hexToByteString(),
                "01".hexToByteString(),
                "a1${AUTH_DATA}6161".hexToByteString(),
                "a1${AUTH_DATA}5825$data".hexToByteString(),
                hex.replace(oldValue = "a50102032620", newValue = "a50102032720").hexToByteString(),
            )
            statements.forEach { attestation ->
                val creation = PasskeyCreation(clientData = client, attestation = attestation)
                checks().created(creation, vector.created) shouldBe null
            }
            val unread = PasskeyCreation(clientData = ByteString(), attestation = vector.creation.attestation)
            checks().created(unread, vector.created) shouldBe null
        }

        test("is refused with an id that is empty or too long") {
            val attestation = vector.creation.attestation
            val data = attestation.substring(attestation.size - DATA_BYTES).toByteArray()
            listOf<Byte>(0, Byte.MAX_VALUE).forEach { size ->
                val sized = data.copyOf()
                sized[LENGTH_AT] = size
                sized[LENGTH_AT + 1] = 0
                AuthenticatorData.of(ByteString(sized)) shouldBe null
            }
        }
    }

    context("a login with a passkey") {
        test("is refused after any change of what was signed") {
            val passkey = vector.passkey()
            val data = vector.bytes("data")
            val signature = vector.bytes("signature")
            val other = vectors.last()
            val forged = listOf(
                vector.assertion(data = data.flipped(0)),
                vector.assertion(data = data.flipped(FLAGS_AT)),
                vector.assertion(data = data.flipped(COUNTER_AT)),
                vector.assertion(signature = signature.flipped(signature.size - 1)),
                vector.assertion(signature = ByteString()),
                vector.assertion(signature = ByteString(ByteArray(LONG))),
                vector.assertion(data = ByteString(ByteArray(LONG))),
                vector.assertion(data = ByteString()),
                vector.assertion(clientData = vector.text("client.create")),
                vector.assertion(clientData = "[]"),
                vector.assertion(clientData = "{"),
                vector.assertion(clientData = " ".repeat(LONG)),
                vector.assertion(credential = other.credential),
            )
            forged.forEach { assertion -> checks().asserted(passkey, assertion, vector.asserted) shouldBe null }
            checks().asserted(passkey, vector.assertion(), vector.created) shouldBe null
            checks().asserted(other.passkey(), vector.assertion(), vector.asserted) shouldBe null
        }

        test("is refused when the counter shows a copy of the passkey") {
            val used = vector.passkey()
            val copied = Passkey(
                credential = used.credential,
                publicKey = used.publicKey,
                counter = COUNTER,
                isBackedUp = false,
            )
            checks().asserted(copied, vector.assertion(), vector.asserted) shouldBe null
        }

        test("is refused when the stored key cannot be read") {
            val used = vector.passkey()
            val broken = Passkey(
                credential = used.credential,
                publicKey = ByteString(),
                counter = 0,
                isBackedUp = false,
            )
            checks().asserted(broken, vector.assertion(), vector.asserted) shouldBe null
        }
    }
})

private const val DATA_BYTES: Int = 164
private const val LONG: Int = 5_000
