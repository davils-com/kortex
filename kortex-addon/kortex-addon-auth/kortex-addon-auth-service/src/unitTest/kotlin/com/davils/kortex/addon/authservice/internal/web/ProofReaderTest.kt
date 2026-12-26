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

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.client.ClientProof
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.oauth.Parameters
import com.davils.krypt.core.encoding.Base64
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val SHOP: String = "shop"
private const val CLIENT: String = "client_id"
private const val PROOF_FIELD: String = "client_secret"
private const val ASSERTION: String = "client_assertion"
private const val PHRASE: String = "synthetic"
private const val PAIR: String = "$SHOP:$PHRASE"
private const val PEER: String = "spiffe://example.org/orders"

private fun read(header: String?, vararg fields: Pair<String, String>): ClientProof? {
    val inquiry = Inquiry(
        desk = Outcome.Failure(Refusal.unknown),
        origin = Origin(network = "192.0.2.7", device = null),
        query = Parameters(emptyList()),
        authorization = header,
        session = null,
        peer = PEER,
    )
    return ProofReader.read(inquiry, Parameters(fields.toList()))
}

private fun basic(text: String): String = "basic ${Base64.encode(text.encodeToByteArray())}"

private fun ClientProof?.told(): String? {
    val proof = this as? ClientProof.Secret
    return proof?.run { Wire.shown(secret) }
}

class ProofReaderTest : FunSpec({
    context("what a client proves itself with") {
        test("is its secret in the header, however the scheme is written") {
            val proof = read(basic("a%3Ab:$PHRASE"))
            proof.shouldNotBeNull().client shouldBe "a:b"
            proof.told() shouldBe PHRASE
            read(basic(PAIR), CLIENT to SHOP).told() shouldBe PHRASE
        }

        test("is refused in a header that says nothing or something else than the form") {
            listOf("Bearer $PHRASE", "Basic ???", basic(SHOP), basic("$SHOP:"), basic("%zz:$PHRASE"), basic("a&b:c"))
                .forEach { header -> read(header) shouldBe null }
            read(basic(PAIR), CLIENT to "other") shouldBe null
            read("Bearer $PHRASE", CLIENT to SHOP) shouldBe null
            read(basic("$SHOP:%zz")) shouldBe null
        }

        test("is one thing only") {
            read(basic(PAIR), PROOF_FIELD to PHRASE) shouldBe null
            read(null, CLIENT to SHOP, PROOF_FIELD to PHRASE, ASSERTION to PHRASE) shouldBe null
        }

        test("is what the form says otherwise, and the peer when it says nothing") {
            read(null) shouldBe null
            read(null, PROOF_FIELD to PHRASE) shouldBe null
            read(null, CLIENT to SHOP, PROOF_FIELD to PHRASE).told() shouldBe PHRASE
            read(null, CLIENT to SHOP).shouldBeInstanceOf<ClientProof.Named>().peer shouldBe PEER
        }

        test("is an assertion only when the form names its type") {
            val type = "client_assertion_type" to "urn:ietf:params:oauth:client-assertion-type:jwt-bearer"
            val typed = read(null, CLIENT to SHOP, ASSERTION to PHRASE, type)
            typed.shouldBeInstanceOf<ClientProof.Assertion>().token shouldBe PHRASE
            val untyped = read(null, CLIENT to SHOP, ASSERTION to PHRASE)
            untyped.shouldBeInstanceOf<ClientProof.Assertion>().token shouldBe ""
        }
    }
})
