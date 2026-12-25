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

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kortex.controlplane.authority.JoinToken
import com.davils.kortex.controlplane.authority.fixture.ORDERS
import com.davils.kortex.controlplane.authority.fixture.SERVICE
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.taken
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.core.environment
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val ttl: Duration = 1.minutes

private fun JoinToken.revealed(): String = text.reveal { chars -> String(chars) }

class TokensTest : FunSpec({
    context("a join token somebody made up") {
        test("is refused without asking etcd when its name or its secret has the wrong form") {
            val crypto = Crypto()
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val tokens = Tokens(client = client, crypto = crypto, entropy = { System.nanoTime() })
                    val token = tokens.create(subject = subject, ttl = ttl).value()
                    val secret = token.revealed().substringAfter('.')
                    val forged = listOf(
                        "${"z".repeat(token.id.length)}.$secret",
                        "${token.id}0.$secret",
                        "${token.id}.short",
                        "${token.id}.$secret.$secret",
                        token.id,
                    )
                    client.forgetCalls()
                    forged.forEach { text ->
                        tokens.taken(text).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                    }
                    client.calls shouldBe emptyMap()
                    tokens.taken(token.revealed()).value() shouldBe subject
                }
            }
        }
    }

    context("a join token whose lease etcd keeps alive for longer than it was to live") {
        test("enrolls until its time is over and not from then on") {
            val time = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
            val crypto = Crypto(environment { clock = time })
            val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val tokens = Tokens(client = client, crypto = crypto, entropy = { System.nanoTime() })
                    val early = tokens.create(subject = subject, ttl = ttl).value()
                    val late = tokens.create(subject = subject, ttl = ttl).value()
                    time.now += ttl - 1.seconds
                    tokens.taken(early.revealed()).value() shouldBe subject
                    time.now += 1.seconds
                    val stored = client.kv.get(Paths.token(late.id))
                    stored.kvs.size shouldBe 1
                    tokens.taken(late.revealed()).failureOrNull() shouldBe AuthorityFailure.InvalidToken
                }
            }
        }
    }
})
