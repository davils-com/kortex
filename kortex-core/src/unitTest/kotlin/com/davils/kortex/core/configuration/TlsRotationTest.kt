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
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.pki.TestPki
import com.davils.krypt.keystore.Identity
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.krypt.tls.tls
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val CERTIFICATES: String = "client.pem"
private const val SERVICE: String = "orders"
private const val TURNS: Int = 4
private const val KEY: String = "client.key"
private const val ANCHOR: String = "ca.pem"

private val turn = 10.seconds

private val described: TlsMaterial = TlsMaterial(
    identity = IdentityMaterial(certificates = CERTIFICATES, key = KEY),
    anchorNames = listOf(ANCHOR),
)

private fun contextOf(pki: TestPki, identity: Identity?): TlsContext {
    val configuration = tls(TlsRole.Client, Crypto()) {
        identities = listOfNotNull(identity)
        trust { anchors = listOf(pki.anchor) }
    }
    return TlsContext(configuration)
}

class TlsRotationTest : FunSpec({
    context("a rotation") {
        test("hands over changed material once, keeps the last good one and reports a failure once") {
            val pki = TestPki.create()
            val other = TestPki.create()
            val stored = MemoryMaterials()
            val first = pki.svid(SERVICE)
            val second = pki.svid(SERVICE)
            stored.identity(certificates = CERTIFICATES, key = KEY, identity = first)
            stored.anchor(ANCHOR, pki.anchor)
            runTest {
                val rotated = mutableListOf<List<Any>>()
                val reports = mutableListOf<String>()
                val rotation = TlsRotation(materials = stored.materials(), material = described, interval = turn)
                val following = launch {
                    rotation.follow(
                        context = contextOf(pki, first),
                        report = { result -> reports += result.toString() },
                    ) { identities, anchors -> rotated += identities + anchors }
                }
                advanceTimeBy(turn * 2 + 1.seconds)
                rotated shouldBe emptyList()
                stored.identity(certificates = CERTIFICATES, key = KEY, identity = second)
                advanceTimeBy(turn * 2)
                rotated shouldBe listOf(listOf(second, pki.anchor))
                stored.remove(KEY)
                advanceTimeBy(turn * 2)
                stored.identity(certificates = CERTIFICATES, key = KEY, identity = second)
                stored.anchor(ANCHOR, other.anchor)
                advanceTimeBy(turn * 2)
                rotated.last() shouldBe listOf(second, other.anchor)
                following.cancel()
                val expiry = "Rotated(expiresAt=${second.chain.minOf { found -> found.notAfter }})"
                reports shouldBe listOf(expiry, "Refused(Missing)", expiry)
            }
        }

        test("tries again what its endpoint refused and rotates an endpoint without an identity") {
            val pki = TestPki.create()
            val other = TestPki.create()
            val stored = MemoryMaterials()
            stored.anchor(ANCHOR, other.anchor)
            val trusting = TlsMaterial(anchorNames = listOf(ANCHOR))
            runTest {
                val reports = mutableListOf<String>()
                val attempts = mutableListOf<Int>()
                val rotation = TlsRotation(materials = stored.materials(), material = trusting, interval = turn)
                val following = launch {
                    rotation.follow(
                        context = contextOf(pki, pki.svid(SERVICE)),
                        report = { result -> reports += result.toString() },
                    ) { identities, _ ->
                        attempts += identities.size
                        check(attempts.size > 2) { "refused" }
                    }
                }
                advanceTimeBy(turn * TURNS + 1.seconds)
                attempts shouldBe listOf(0, 0, 0)
                following.cancel()
                reports shouldBe listOf("Refused(Refused)", "Rotated(expiresAt=none)")
            }
        }

        test("tells that the material in use is readable again") {
            val pki = TestPki.create()
            val stored = MemoryMaterials()
            stored.anchor(ANCHOR, pki.anchor)
            val trusting = TlsMaterial(anchorNames = listOf(ANCHOR))
            runTest {
                val reports = mutableListOf<String>()
                val rotation = TlsRotation(materials = stored.materials(), material = trusting, interval = turn)
                val following = launch {
                    rotation.follow(
                        context = contextOf(pki, null),
                        report = { result -> reports += result.toString() },
                    ) { _, _ -> error("nothing changed") }
                }
                stored.remove(ANCHOR)
                advanceTimeBy(turn * 2 + 1.seconds)
                stored.anchor(ANCHOR, pki.anchor)
                advanceTimeBy(turn * 2)
                following.cancel()
                reports.size shouldBe 2
                reports.last() shouldBe "Recovered"
            }
        }

        test("refuses an interval out of range and names its material") {
            val materials = MemoryMaterials().materials()
            listOf(999.milliseconds, 1.days + 1.milliseconds).forEach { interval ->
                TlsRotation.isInterval(interval) shouldBe false
                shouldThrow<IllegalArgumentException> { TlsRotation(materials, described, interval) }
            }
            listOf(TlsRotation.MINIMUM_INTERVAL, TlsRotation.MAXIMUM_INTERVAL).forEach { interval ->
                TlsRotation(materials, described, interval).interval shouldBe interval
            }
            TlsRotation(materials, described).toString() shouldContain "interval=1m"
        }
    }
})
