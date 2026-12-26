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

@file:OptIn(DavilsInternal::class, ExperimentalCoroutinesApi::class)

package com.davils.kortex.core.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import com.davils.krypt.keystore.material.MaterialFailure
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val NAME: String = "auth/keys"
private const val REFUSED: String = "Refused(Refused)"
private const val ROTATED: String = "Rotated(expiresAt=none)"

private const val TURNS: Int = 4

private val turn = 10.seconds

private fun line(id: String, filler: Int): String {
    val bytes = ByteArray(KeyRing.KEY_BYTES) { filler.toByte() }
    return "$id ${Base64.encode(bytes = bytes, alphabet = Base64Alphabet.Url, padding = false)}"
}

class KeyRingRotationTest : FunSpec({
    context("the rotation of a key ring") {
        test("loads the ring or tells why it cannot") {
            val stored = MemoryMaterials()
            val rotation = KeyRingRotation(stored.materials(), NAME)
            rotation.interval shouldBe TlsRotation.DEFAULT_INTERVAL
            rotation.load().failureOrNull() shouldBe MaterialFailure.Missing
            stored.secret(name = NAME, text = "broken")
            rotation.load().failureOrNull() shouldBe MaterialFailure.Malformed
            stored.secret(name = NAME, text = line("a", 1) + "\n")
            rotation.load().getOrNull()?.ids shouldBe listOf("a")
        }

        test("hands over a changed ring once, keeps the last good one and reports a failure once") {
            val stored = MemoryMaterials()
            stored.secret(name = NAME, text = line("a", 1))
            val rotation = KeyRingRotation(materials = stored.materials(), name = NAME, interval = turn)
            runTest {
                val rotated = mutableListOf<List<String>>()
                val reports = mutableListOf<String>()
                val attempts = mutableListOf<KeyRing>()
                val loaded = rotation.load().getOrNull()
                val started = loaded.shouldNotBeNull()
                val following = launch {
                    rotation.follow(ring = started, report = { result -> reports += result.toString() }) { ring ->
                        attempts += ring
                        check(attempts.size > 1)
                        rotated += ring.ids
                    }
                }
                advanceTimeBy(turn * 2 + 1.seconds)
                rotated shouldBe emptyList()
                stored.remove(NAME)
                advanceTimeBy(turn * 2)
                stored.secret(name = NAME, text = line("a", 1))
                advanceTimeBy(turn * 2)
                reports shouldBe listOf("Refused(Missing)", "Recovered")
                stored.secret(name = NAME, text = line("b", 2) + "\n" + line("a", 1))
                advanceTimeBy(turn * TURNS)
                following.cancel()
                rotated shouldBe listOf(listOf("b", "a"))
                reports.drop(2) shouldBe listOf(REFUSED, ROTATED)
            }
        }

        test("refuses an interval out of range and shows no key") {
            val materials = MemoryMaterials().materials()
            listOf(1.milliseconds, 2.days).forEach { interval ->
                shouldThrow<IllegalArgumentException> {
                    KeyRingRotation(materials = materials, name = NAME, interval = interval)
                }.message shouldContain "The interval must be from"
            }
            KeyRingRotation(materials, NAME).toString() shouldBe "KeyRingRotation(name=$NAME, interval=1m)"
        }
    }
})
