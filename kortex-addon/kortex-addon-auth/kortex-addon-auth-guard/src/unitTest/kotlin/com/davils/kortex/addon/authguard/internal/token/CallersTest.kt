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

package com.davils.kortex.addon.authguard.internal.token

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.kore.core.principal.PrincipalKind
import com.davils.kore.core.principal.principal
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.fixture.Tokens
import com.davils.krypt.jose.JsonValue
import com.davils.krypt.jose.jwt.JwtClaims
import com.davils.krypt.jose.jwt.jwtClaims
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

private const val ADA: String = "ada"
private const val TENANT: String = "acme"
private const val ORDERS: String = "orders"
private const val PAYMENT: String = "payment"
private const val SHOP: String = "shop"
private const val ADDRESS: String = "192.0.2.7"
private const val SYNTHETIC: String = "synthetic"

private fun claimsOf(vararg facts: Pair<String, JsonValue>): JwtClaims = jwtClaims {
    tokenSubject = ADA
    facts.forEach { (name, value) -> claim(name, value) }
}

private fun actor(name: JsonValue, former: JsonValue.Object? = null): JsonValue.Object =
    JsonValue.Object(listOfNotNull("sub" to name, former?.let { found -> "act" to found }))

class CallersTest : FunSpec({
    context("the caller of a token") {
        test("is a user with the strength of the login, the app and every agent on the way") {
            val way = actor(JsonValue.Text(ORDERS), actor(JsonValue.Integer(1), actor(JsonValue.Text(PAYMENT))))
            val claims = claimsOf(
                "client_id" to JsonValue.Text(ORDERS),
                "azp" to JsonValue.Text(SHOP),
                "scope" to JsonValue.Text("orders  payment "),
                "acr" to JsonValue.Text(Assurance.Multiple.reference),
                "auth_time" to JsonValue.Integer(Tokens.start.epochSeconds),
                "sid" to JsonValue.Text("s-1"),
                "act" to way,
            )
            val principal = Callers.principalOf(claims = claims, tenant = TENANT, token = SYNTHETIC)
            val caller = checkNotNull(Callers.callerOf(principal))
            caller.isUser shouldBe true
            caller.client shouldBe SHOP
            caller.scopes shouldBe setOf(ORDERS, PAYMENT)
            caller.agents shouldBe listOf(ORDERS, PAYMENT)
            caller.assurance shouldBe Assurance.Multiple
            caller.authenticatedAt shouldBe Tokens.start
            "$caller" shouldBe "AuthCaller($TENANT, isUser=true)"
            "$principal" shouldNotContain SYNTHETIC
        }

        test("without any fact about a user is a service that may do nothing") {
            val principal = Callers.principalOf(claims = claimsOf(), tenant = TENANT, token = SYNTHETIC)
            principal.kind shouldBe PrincipalKind.Service
            val caller = checkNotNull(Callers.callerOf(principal))
            caller.client shouldBe ""
            caller.scopes shouldBe emptySet()
            caller.agents shouldBe emptyList()
            caller.assurance shouldBe null
        }

        test("is nobody without a token of the auth service") {
            Callers.callerOf(principal(ADA) { }) shouldBe null
            Callers.callerOf(principal(ADA) { tenant = TENANT }) shouldBe null
            val bare = principal(ADA) {
                tenant = TENANT
                attribute(name = Callers.TOKEN, value = SYNTHETIC)
            }
            checkNotNull(Callers.callerOf(bare)).client shouldBe ""
        }

        test("keeps the address the call came from, if there is one") {
            val principal = Callers.principalOf(claims = claimsOf(), tenant = TENANT, token = SYNTHETIC)
            Callers.addressOf(Callers.at(principal, address = null)) shouldBe null
            val address = IpAddress.parseOrNull(ADDRESS)
            Callers.addressOf(Callers.at(principal, address)) shouldBe address
        }
    }
})
