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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kortex.addon.authservice.fixture.ringOf
import com.davils.kortex.core.configuration.KeyRing
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.environment
import com.davils.krypt.core.policy.CryptoProfile
import com.davils.krypt.core.policy.cryptoPolicy
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain

private const val OLD: String = "p1"
private const val NEW: String = "p2"

private val phrase = SecretText.of("a phrase for the tests")
private const val CHEAP: Int = 1_000
private val present = Crypto()

private suspend fun passwordsOf(ring: KeyRing, crypto: Crypto = present): Passwords = Passwords(
    crypto = crypto,
    work = PasswordWork(parallel = 1, waiting = 1),
    peppers = { ring },
    decoy = Passwords.decoy(crypto, ring.current),
)

class PasswordsTest : FunSpec({
    context("a stored password") {
        test("matches its password alone, however the text is composed") {
            val passwords = passwordsOf(ringOf(OLD))
            val stored = passwords.hash(SecretText.of("Caf\u00E9 am Morgen")).shouldNotBeNull()
            passwords.check(SecretText.of("Cafe\u0301 am Morgen"), stored) shouldBe PasswordCheck.Right
            passwords.check(SecretText.of("Cafe am Morgen"), stored) shouldBe PasswordCheck.Wrong
            stored.toString() shouldNotContain stored.hash
        }

        test("is outdated once its pepper is no longer the current one, and lost without it") {
            val hashed = passwordsOf(ringOf(OLD)).hash(phrase)
            val stored = hashed.shouldNotBeNull()
            stored.pepper shouldBe OLD
            passwordsOf(ringOf(NEW, OLD)).check(phrase, stored) shouldBe PasswordCheck.Outdated
            passwordsOf(ringOf(NEW)).check(phrase, stored) shouldBe PasswordCheck.Wrong
        }

        test("is outdated once it was cheaper to guess than it may be today") {
            val cheap = cryptoPolicy(CryptoProfile.Modern) { minimumIterations = CHEAP }
            val ring = ringOf(OLD)
            val former = Crypto(environment { policy = cheap })
            val stored = passwordsOf(ring, crypto = former).hash(phrase)
            passwordsOf(ring).check(phrase, stored.shouldNotBeNull()) shouldBe PasswordCheck.Outdated
        }

        test("is never right for an account that does not exist") {
            passwordsOf(ringOf(OLD)).check(phrase, null) shouldBe PasswordCheck.Wrong
        }

        test("is not checked when too much work waits already") {
            val passwords = Passwords(
                crypto = present,
                work = PasswordWork(parallel = 1, waiting = -1),
                peppers = { ringOf(OLD) },
                decoy = StoredPassword(hash = "", pepper = OLD),
            )
            passwords.check(phrase, null) shouldBe null
            passwords.hash(phrase) shouldBe null
        }
    }
})
