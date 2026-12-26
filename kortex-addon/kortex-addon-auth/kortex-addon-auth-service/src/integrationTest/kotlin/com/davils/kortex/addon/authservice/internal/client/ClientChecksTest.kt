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

package com.davils.kortex.addon.authservice.internal.client

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.AuthSession
import com.davils.kortex.addon.authservice.ClientAuthentication
import com.davils.kortex.addon.authservice.ClientFailure
import com.davils.kortex.addon.authservice.OAuthClient
import com.davils.kortex.addon.authservice.fixture.KeyBench
import com.davils.kortex.addon.authservice.fixture.ORDERS
import com.davils.kortex.addon.authservice.fixture.PAYMENT
import com.davils.kortex.addon.authservice.fixture.SHOP
import com.davils.kortex.addon.authservice.fixture.Statements
import com.davils.kortex.addon.authservice.fixture.agent
import com.davils.kortex.addon.authservice.fixture.shop
import com.davils.kortex.addon.authservice.internal.tenant.TenantDirectory
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.jose.jwk.JsonWebKeys
import com.davils.krypt.jose.jwk.JwkSet
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

private const val PEER: String = "spiffe://example.org/service/orders"

private suspend fun secretOf(session: AuthSession, slug: String): SecretText {
    val secret = session.issueClientSecret(tenant = slug, client = ORDERS)
    return secret.getOrNull().shouldNotBeNull()
}

class ClientChecksTest : FunSpec({
    context("a client with keys") {
        test("is believed for a short statement to this service, once") {
            KeyBench.serve { keys ->
                val bench = keys.bench
                val crypto = keys.crypto
                val pair = crypto.keys.generate(KeyType.P256)
                val set = JwkSet(listOf(JsonWebKeys(crypto).of(pair.publicKey))).encode()
                val client = agent(authentication = ClientAuthentication.Key, keys = set)
                bench.within { Clients(this, bench.tenantId).put(client, bench.clock.now()) }
                val statements = Statements(bench, pair)
                val token = statements.token()
                statements.accepts(token) shouldBe true
                statements.accepts(token) shouldBe false
                val stranger = crypto.keys.generate(KeyType.P256)
                listOf(
                    statements.token(lifetime = 11.minutes),
                    statements.token(lifetime = (-2).minutes),
                    statements.token(parties = listOf("https://example.org/auth/other")),
                    statements.token(parties = listOf("${Statements.ISSUER}/token")),
                    statements.token(parties = listOf(Statements.ISSUER, "https://evil.example.org")),
                    statements.token(parties = emptyList()),
                    statements.token(subject = PAYMENT),
                    statements.token(key = stranger),
                    statements.token(lifetime = null),
                    "no-token",
                ).forEach { refused -> statements.accepts(refused) shouldBe false }
                statements.accepts(ClientProof.Named(ORDERS, null)) shouldBe false
                statements.accepts(ClientProof.Secret(ORDERS, bench.tools.tokens.next())) shouldBe false
            }
        }
    }

    context("a client that has keys and proves itself by a secret") {
        test("is not believed for a statement") {
            KeyBench.serve { keys ->
                val bench = keys.bench
                val pair = keys.crypto.keys.generate(KeyType.P256)
                val set = JwkSet(listOf(JsonWebKeys(keys.crypto).of(pair.publicKey))).encode()
                bench.within { Clients(this, bench.tenantId).put(agent(keys = set), bench.clock.now()) }
                val statements = Statements(bench, pair)
                statements.accepts(statements.token()) shouldBe false
            }
        }
    }

    context("a client with a certificate") {
        test("is the one the mesh names") {
            KeyBench.serve { keys ->
                val bench = keys.bench
                val client = agent(authentication = ClientAuthentication.Peer, peer = PEER)
                bench.within { Clients(this, bench.tenantId).put(client, bench.clock.now()) }
                val statements = Statements(bench, keys.crypto.keys.generate(KeyType.P256))
                statements.accepts(ClientProof.Named(client = ORDERS, peer = PEER)) shouldBe true
                statements.accepts(ClientProof.Named(client = ORDERS, peer = "$PEER-2")) shouldBe false
                statements.accepts(ClientProof.Named(ORDERS, null)) shouldBe false
                statements.accepts(statements.token()) shouldBe false
            }
        }
    }

    context("a client with secrets") {
        test("changes over to a new one while the old one still works") {
            KeyBench.serve { keys ->
                val bench = keys.bench
                val session = AuthSession(
                    database = bench.tenants,
                    tools = bench.tools,
                    directory = TenantDirectory(bench.tenants, bench.clock),
                )
                val slug = "t-${bench.tenantId}"
                session.putClient(slug, agent()) shouldBe Outcome.Success(Unit)
                val statements = Statements(bench, keys.crypto.keys.generate(KeyType.P256))
                val old = secretOf(session, slug)
                val new = secretOf(session, slug)
                listOf(old, new).forEach { secret ->
                    statements.accepts(ClientProof.Secret(ORDERS, secret)) shouldBe true
                }
                bench.clock.advance(1.days)
                statements.accepts(ClientProof.Secret(ORDERS, old)) shouldBe false
                statements.accepts(ClientProof.Secret(ORDERS, new)) shouldBe true
                statements.accepts(ClientProof.Secret(ORDERS, SecretText.of("x"))) shouldBe false
            }
        }

        test("is changed only when it exists and makes sense") {
            KeyBench.serve { keys ->
                val bench = keys.bench
                val session = AuthSession(
                    database = bench.tenants,
                    tools = bench.tools,
                    directory = TenantDirectory(bench.tenants, bench.clock),
                )
                val slug = "t-${bench.tenantId}"
                session.putClient(slug, OAuthClient()).failureOrNull() shouldBe ClientFailure.Malformed
                session.putClient("nowhere", shop()).failureOrNull() shouldBe ClientFailure.UnknownTenant
                val unknown = session.issueClientSecret(tenant = slug, client = SHOP)
                unknown.failureOrNull() shouldBe ClientFailure.UnknownClient
                session.putClient(slug, shop()) shouldBe Outcome.Success(Unit)
                session.issueClientSecret(tenant = slug, client = SHOP).failureOrNull() shouldBe ClientFailure.Malformed
                keys.storage.execute("revoke all on kortex_auth.clients from ${keys.storage.user}")
                session.putClient(slug, shop()).failureOrNull() shouldBe ClientFailure.Unavailable
                keys.storage.execute("revoke all on kortex_auth.tenants from ${keys.storage.user}")
                bench.clock.advance(1.minutes)
                session.putClient(slug, shop()).failureOrNull() shouldBe ClientFailure.Unavailable
            }
        }
    }
})
