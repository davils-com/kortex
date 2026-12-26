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

package com.davils.kortex.addon.authservice.internal.factor

import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.krypt.core.SecretBytes
import com.davils.krypt.primitive.Crypto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val SHA1_SEED: String = "12345678901234567890"
private const val SHA256_SEED: String = "12345678901234567890123456789012"

private val period = 30.seconds
private val now = Instant.fromEpochSeconds(1_111_111_111)

private val sha1Vectors = mapOf(
    59L to "287082",
    1_111_111_109L to "081804",
    1_111_111_111L to "050471",
    1_234_567_890L to "005924",
    2_000_000_000L to "279037",
    20_000_000_000L to "353130",
)

private val sha256Vectors = mapOf(
    59L to "119246",
    1_111_111_109L to "084774",
    1_111_111_111L to "062674",
    1_234_567_890L to "819424",
    2_000_000_000L to "698825",
    20_000_000_000L to "737706",
)

private fun keyOf(seed: String): SecretBytes = SecretBytes.adopt(seed.encodeToByteArray())

class TotpTest : FunSpec({
    context("the codes of an authenticator") {
        test("are the ones of RFC 6238") {
            val sha1 = Totp(Crypto(), TotpDigest.Sha1)
            val sha256 = Totp(Crypto(), TotpDigest.Sha256)
            sha1Vectors.forEach { (seconds, code) ->
                sha1.codeAt(keyOf(SHA1_SEED), sha1.stepAt(Instant.fromEpochSeconds(seconds))) shouldBe code
            }
            sha256Vectors.forEach { (seconds, code) ->
                sha256.codeAt(keyOf(SHA256_SEED), sha256.stepAt(Instant.fromEpochSeconds(seconds))) shouldBe code
            }
        }

        test("match one step early or late and no further") {
            val totp = Totp(Crypto(), TotpDigest.Sha1)
            val key = keyOf(SHA1_SEED)
            val step = totp.stepAt(now)
            val code = totp.codeAt(key, step)
            val matched = listOf(-2, -1, 0, 1, 2).map { steps ->
                totp.matchingStep(key = key, code = code, now = now + period * steps, lastStep = null)
            }
            matched shouldBe listOf(null, step, step, step, null)
        }

        test("work once: a used step and every earlier one is refused") {
            val totp = Totp(Crypto(), TotpDigest.Sha1)
            val key = keyOf(SHA1_SEED)
            val step = totp.stepAt(now)
            val code = totp.codeAt(key, step)
            val matched = listOf(step - 1, step, step + 1).map { last ->
                totp.matchingStep(key = key, code = code, now = now, lastStep = last)
            }
            matched shouldBe listOf(step, null, null)
        }

        test("refuse everything that is no code") {
            val totp = Totp(Crypto(), TotpDigest.Sha1)
            listOf("", "05047", "0504711", "abcdef", "０５０４７１").forEach { code ->
                totp.matchingStep(key = keyOf(SHA1_SEED), code = code, now = now, lastStep = null) shouldBe null
            }
        }
    }
})
