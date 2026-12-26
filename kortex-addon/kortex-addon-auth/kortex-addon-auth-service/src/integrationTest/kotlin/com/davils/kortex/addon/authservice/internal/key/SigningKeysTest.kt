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

package com.davils.kortex.addon.authservice.internal.key

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.TokenAlgorithm
import com.davils.kortex.addon.authservice.fixture.KeyBench
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.krypt.jose.jws.JwsAlgorithm
import com.davils.krypt.jose.jwt.Jwt
import com.davils.krypt.jose.jwt.jwtClaims
import com.davils.krypt.jose.jwt.jwtValidator
import com.davils.krypt.keyset.KeysetFailure
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

private val rules: SigningRules = SigningRules()

class SigningKeysTest : FunSpec({
    context("the keys of a tenant") {
        test("are created once, whichever instance asks first") {
            KeyBench.serve { keys ->
                val first = keys.keys()
                val second = keys.keys()
                keys.rotate(first) shouldBe false
                keys.signer(first) shouldBe keys.signer(second)
                keys.published(first) shouldHaveSize 1
            }
        }

        test("sign with a new key only after every agent had time to read it, and forget the old one last") {
            KeyBench.serve { keys ->
                val signing = keys.keys()
                val old = keys.signer(signing)
                keys.bench.clock.advance(rules.age)
                keys.rotate(signing) shouldBe true
                keys.published(signing) shouldHaveSize 2
                keys.signer(signing) shouldBe old
                keys.rotate(signing) shouldBe false
                keys.bench.clock.advance(rules.lead)
                val new = keys.signer(signing)
                new shouldNotBe old
                keys.rotate(signing) shouldBe true
                keys.published(signing) shouldContain old
                keys.bench.clock.advance(rules.overlap - 1.seconds)
                keys.rotate(signing) shouldBe false
                keys.bench.clock.advance(1.seconds)
                keys.rotate(signing) shouldBe true
                keys.published(signing) shouldNotContain old
                keys.signer(signing) shouldBe new
            }
        }

        test("are changed for every tenant, and each change is told") {
            KeyBench.serve { keys ->
                val told = mutableListOf<Uuid>()
                val signing = keys.keys()
                val _ = keys.signer(signing)
                val rotation = Rotation(keys.bench.tenants, signing) { tenant -> told += tenant }
                rotation.rotate() shouldBe true
                told shouldHaveSize 0
                keys.bench.clock.advance(rules.age)
                rotation.rotate() shouldBe true
                told shouldBe listOf(keys.bench.tenantId)
            }
        }

        test("move to another algorithm while the tokens of the old one stay valid") {
            KeyBench.serve { keys ->
                val before = keys.keys()
                val jwt = Jwt(keys.crypto)
                val at = keys.bench.clock.now()
                val claims = jwtClaims { expiresAt = at + 3.hours }
                val signer = keys.chain(before).signerAt(at)
                signer.algorithm shouldBe JwsAlgorithm.ES384
                val token = jwt.sign(claims = claims, key = signer.key, algorithm = signer.algorithm)
                val after = keys.keys(SigningRules(algorithm = TokenAlgorithm.Es256))
                keys.rotate(after) shouldBe false
                keys.bench.clock.advance(rules.lead)
                keys.rotate(after) shouldBe true
                keys.signer(after) shouldBe signer.key.keyId
                keys.bench.clock.advance(rules.lead)
                keys.chain(after).signerAt(keys.bench.clock.now()).algorithm shouldBe JwsAlgorithm.ES256
                val validator = jwtValidator { algorithms(JwsAlgorithm.ES384, JwsAlgorithm.ES256) }
                val valid = jwt.validate(token = token, validator = validator, keys = keys.chain(after).verifying)
                valid.getOrNull().shouldNotBeNull()
                keys.bench.clock.advance(rules.overlap)
                keys.rotate(after) shouldBe true
                keys.published(after) shouldHaveSize 1
            }
        }

        test("are useless in the hands of another tenant or without the database") {
            KeyBench.serve { keys ->
                val signing = keys.keys()
                "${keys.chain(signing)}" shouldNotContain checkNotNull(keys.signer(signing))
                val other = LoginBench.of(keys.bench.database)
                keys.storage.execute(
                    "insert into kortex_auth.keysets select '${other.tenantId}', 'tokens/${other.tenantId}', " +
                        "revision, sealed from kortex_auth.keysets",
                )
                signing.of(other.tenantId).failureOrNull() shouldBe KeysetFailure.DecryptionFailed
                keys.storage.execute("revoke all on kortex_auth.keysets from ${keys.storage.user}")
                keys.bench.clock.advance(1.minutes)
                signing.of(keys.bench.tenantId).failureOrNull() shouldBe KeysetFailure.Unavailable
                signing.rotate(keys.bench.tenantId).failureOrNull() shouldBe KeysetFailure.Unavailable
            }
        }
    }
})
