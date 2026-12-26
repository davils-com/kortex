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

package com.davils.kortex.addon.authservice

import com.davils.kore.core.validation.validate
import com.davils.kortex.fixture.configuration.checkRoundTrips
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain

private const val CALLBACK: String = "https://shop.example.org/callback"
private const val NAME: String = "The shop"
private const val SHOP: String = "shop"
private const val PEER: String = "spiffe://example.org/service/orders"
private const val KEYS: String = """{"keys":[]}"""
private const val LONG: Int = 101
private val machine: Set<GrantKind> = setOf(GrantKind.ClientCredentials)

private val full: OAuthClient = OAuthClient(
    id = "orders",
    name = "Orders",
    authentication = ClientAuthentication.Key,
    isTrusted = true,
    isSecondFactorRequired = true,
    isPushRequired = true,
    keys = KEYS,
    peer = PEER,
    allowedGrants = GrantKind.entries.toSet(),
    allowedRedirects = listOf(CALLBACK),
    allowedLogoutRedirects = listOf(CALLBACK),
    allowedScopes = setOf("orders.read"),
    allowedAudiences = setOf("payment"),
)

private fun client(
    redirects: List<String> = listOf(CALLBACK),
    scopes: Set<String> = emptySet(),
    id: String = SHOP,
): OAuthClient = OAuthClient(id = id, name = NAME, allowedRedirects = redirects, allowedScopes = scopes)

private fun machine(authentication: ClientAuthentication, keys: String? = null, peer: String? = null): OAuthClient =
    OAuthClient(
        id = SHOP,
        name = NAME,
        authentication = authentication,
        keys = keys,
        peer = peer,
        allowedGrants = machine,
    )

private fun isValid(client: OAuthClient): Boolean = client.validate("client").isValid

class OAuthClientTest : FunSpec({
    context("a client") {
        test("keeps its values and tells them from others") {
            checkRoundTrips(serializer = OAuthClient.serializer(), empty = OAuthClient(), full = full)
            full shouldNotBe OAuthClient()
            full.equals(SHOP) shouldBe false
            full.toString() shouldContain """id="orders", authentication=Key"""
        }

        test("returns users to safe addresses only") {
            listOf(
                CALLBACK,
                "https://shop.example.org:8443/a?b=c",
                "http://127.0.0.1/callback",
                "http://[::1]:4000/callback",
                "http://localhost/callback",
                "org.example.shop:/callback",
            ).forEach { address -> isValid(client(redirects = listOf(address))) shouldBe true }
            listOf(
                "http://shop.example.org/callback",
                "$CALLBACK#fragment",
                "https://user@shop.example.org/",
                "https:///callback",
                "http://localhost.evil.example/",
                "javascript:alert(1)",
                "shop:/callback",
                "https://shop.example.org/a b",
                "https://shop.example.org/\u00E4",
                "https://shop.example.org/" + "a".repeat(LONG * LONG),
                "",
            ).forEach { address -> isValid(client(redirects = listOf(address))) shouldBe false }
            isValid(client(redirects = emptyList())) shouldBe false
            isValid(client(redirects = List(Limits.MAX_REDIRECTS + 1) { index -> "$CALLBACK/$index" })) shouldBe false
        }

        test("has an id and scopes that fit into a token") {
            listOf("", "a b", "-a", "a".repeat(LONG), "67e55044-10b1-426f-9247-bb680e5fe0c8").forEach { id ->
                isValid(client(id = id)) shouldBe false
            }
            listOf("", "a b", "a\"b", "ä").forEach { scope ->
                isValid(client(scopes = setOf(scope))) shouldBe false
            }
            val many = List(Limits.MAX_SCOPES + 1) { index -> "s$index" }
            isValid(client(scopes = many.toSet())) shouldBe false
        }

        test("that acts without a user proves who it is, with what belongs to its way") {
            isValid(machine(ClientAuthentication.None)) shouldBe false
            isValid(machine(ClientAuthentication.Secret)) shouldBe true
            isValid(machine(ClientAuthentication.Secret, keys = KEYS)) shouldBe false
            isValid(machine(ClientAuthentication.Secret, peer = PEER)) shouldBe false
            isValid(machine(ClientAuthentication.Secret, keys = "no keys")) shouldBe false
            isValid(machine(ClientAuthentication.Secret, peer = "no peer")) shouldBe false
            isValid(machine(ClientAuthentication.Key, keys = KEYS)) shouldBe true
            listOf(null, "{}", "no json").forEach { keys ->
                isValid(machine(ClientAuthentication.Key, keys = keys)) shouldBe false
            }
            isValid(machine(ClientAuthentication.Peer, peer = PEER)) shouldBe true
            val long = PEER + "a".repeat(2 * LONG)
            listOf(null, "orders", long).forEach { peer ->
                isValid(machine(ClientAuthentication.Peer, peer = peer)) shouldBe false
            }
        }
    }
})
