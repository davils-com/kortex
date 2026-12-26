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

package com.davils.kortex.controlplane.authority.internal.api

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.controlplane.authority.AuthorityBuilder
import com.davils.kortex.controlplane.authority.AuthorityEvent
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.IssuingAuthority
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.taken
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.issuance.Issuer
import com.davils.kortex.controlplane.authority.internal.issuance.Presented
import com.davils.kortex.controlplane.authority.internal.log
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kortex.controlplane.authority.internal.state.Tokens
import com.davils.kortex.controlplane.authority.internal.state.tokenOf
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.network.api.authority.model.AuthorityJoinTokenRequest
import com.davils.kortex.network.api.authority.operation.AuthorityCreateJoinTokenResponse
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.time.Duration.Companion.minutes

private const val DAY_SECONDS: Int = 86_400

private suspend fun withTokens(
    seen: MutableList<AuthorityEvent> = mutableListOf(),
    block: suspend (TokensApi, Tokens, BrokenEtcd) -> Unit,
) {
    val root = rootOf()
    val builder = AuthorityBuilder()
    builder.crypto = root.crypto
    builder.certificate = root.certificate
    builder.signer = root.signer
    builder.trustDomain = TRUST_DOMAIN
    builder.admin(OPERATOR)
    withMemoryEtcd { etcd ->
        etcd.withClient { broken ->
            val repository = EtcdRepository(client = broken, crypto = root.crypto)
            val ca = CertificateAuthority(
                crypto = root.crypto,
                certificate = root.certificate,
                signer = root.signer,
                repository = repository,
            )
            val tokens = Tokens(client = broken, crypto = root.crypto, entropy = { System.nanoTime() })
            val authority = IssuingAuthority(
                configuration = builder.build(),
                trustDomain = TrustDomain.of(TRUST_DOMAIN),
                authority = ca,
                issuer = Issuer(crypto = root.crypto, authority = ca, chain = emptyList(), validity = 1.minutes),
                tokens = tokens,
                presented = Presented(authority = ca, repository = repository),
                report = { event -> seen += event },
            )
            block(TokensApi { authority }, tokens, broken)
        }
    }
}

private suspend fun TokensApi.askedBy(caller: String, ttlSeconds: Int? = null): AuthorityCreateJoinTokenResponse =
    withPrincipal(principal(caller)) {
        createJoinToken(AuthorityJoinTokenRequest(service = ORDERS, ttlSeconds = ttlSeconds))
    }

class TokensApiTest : FunSpec({
    context("the join tokens over the mesh") {
        test("are handed to an admin, enroll once, and are published without the token") {
            val seen = mutableListOf<AuthorityEvent>()
            withTokens(seen) { api, tokens, client ->
                val created = api.askedBy(OPERATOR).shouldBeInstanceOf<AuthorityCreateJoinTokenResponse.Ok>().body
                val kept = client.kv.get(Paths.token(created.id)).kvs
                tokenOf(kept.single().value).by shouldBe OPERATOR
                created.subject shouldBe ORDERS_ID
                created.toString() shouldNotContain created.token
                val event = seen.single()
                event.toString() shouldBe "JoinTokenCreated(${created.id}, $ORDERS_ID, by=$OPERATOR)"
                event.toString() shouldNotContain created.token
                tokens.taken(created.token).value().text shouldBe ORDERS_ID
                tokens.taken(created.token).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                val limited = api.askedBy(OPERATOR, ttlSeconds = DAY_SECONDS)
                limited.shouldBeInstanceOf<AuthorityCreateJoinTokenResponse.Ok>()
            }
        }

        test("enroll nobody with an id that is no lower-case hex or a secret that is cut short") {
            withTokens { api, tokens, _ ->
                val created = api.askedBy(OPERATOR).shouldBeInstanceOf<AuthorityCreateJoinTokenResponse.Ok>().body
                val token = created.token
                val id = token.substringBefore('.')
                val secret = token.substringAfter('.')
                val names = listOf("/", ":", "`", "g", "A").map { char -> char.repeat(id.length) }
                val broken = names.map { name -> "$name.$secret" } + listOf(id, "$id.", "$id.${secret.drop(1)}")
                broken.forEach { made ->
                    tokens.taken(made).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                }
                tokens.taken(token).value().text shouldBe ORDERS_ID
            }
        }

        test("are refused to everyone else, for longer than a day and while etcd fails") {
            val seen = mutableListOf<AuthorityEvent>()
            withTokens(seen) { api, _, broken ->
                api.askedBy(ORDERS_ID).shouldBeInstanceOf<AuthorityCreateJoinTokenResponse.Forbidden>()
                api
                    .createJoinToken(AuthorityJoinTokenRequest(service = ORDERS))
                    .shouldBeInstanceOf<AuthorityCreateJoinTokenResponse.Forbidden>()
                api
                    .askedBy(OPERATOR, ttlSeconds = DAY_SECONDS + 1)
                    .shouldBeInstanceOf<AuthorityCreateJoinTokenResponse.BadRequest>()
                broken.isBroken = true
                api.askedBy(OPERATOR).shouldBeInstanceOf<AuthorityCreateJoinTokenResponse.ServiceUnavailable>()
                broken.isBroken = false
                seen shouldBe emptyList()
            }
        }

        test("are logged with who asked for them, the authority itself included") {
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf("service", ORDERS)
            val logs = Logs()
            listOf(OPERATOR, null).forEach { by ->
                logs.log(AuthorityEvent.JoinTokenCreated(id = "0011", subject = subject, by = by))
            }
            logs.entries shouldBe List(2) { LogLevel.Info to "A join token was handed out" }
            logs.log(AuthorityEvent.CertificateLimitReached(subject = subject, limit = 1))
            logs.entries.last().first shouldBe LogLevel.Warn
        }
    }
})
