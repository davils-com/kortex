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

package com.davils.kortex.agent.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.random.Entropy
import com.davils.kortex.agent.AgentBuilder
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.TrustAnchors
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val SEQUENCE: Long = 5L
private const val SERVICE: String = "service"
private const val ORDERS: String = "orders"

private suspend fun rootOf(): Certificate {
    val pki = TestPki.create()
    return pki.bundles.bundles
        .single()
        .x509Authorities
        .single()
}

private suspend fun anchoredOf(sequence: Long = SEQUENCE): Anchored {
    val pki = TestPki.create()
    return Anchored.of(pki.trustDomain, listOf(rootOf()), sequence)
}

private fun Anchored.takes(offered: List<Certificate>, sequence: Long, isOverlapRequired: Boolean): Boolean =
    isAccepted(current = this, offered = offered, sequence = sequence, isOverlapRequired = isOverlapRequired)

private const val RENAMED: String = "ca"

class AnchorsTest : FunSpec({
    context("the anchors of other cells") {
        test("are kept for foreign trust domains with one to eight authorities, at most for sixty-four cells") {
            val current = anchoredOf()
            val root = rootOf()
            val peers = (0..Anchored.MAX_PEERS).associate { index ->
                TrustDomain.of(
                    "cell-$index.test",
                ) to listOf(root)
            }
            val offered = peers +
                mapOf(
                    current.trustDomain to listOf(root),
                    TrustDomain.of("empty.test") to emptyList(),
                    TrustDomain.of("crowded.test") to List(MAX_ANCHORS + 1) { root },
                )
            val federated = current.federated(offered)
            federated.peers.size shouldBe Anchored.MAX_PEERS
            federated.peers.keys.none { domain -> domain.name in setOf("empty.test", "crowded.test") } shouldBe true
            federated.trusts(current.trustDomain.idOf(SERVICE, ORDERS)) shouldBe true
            federated.trusts(TrustDomain.of("cell-0.test").idOf(SERVICE, ORDERS)) shouldBe true
            federated.trusts(TrustDomain.of("stranger.test").idOf(SERVICE, ORDERS)) shouldBe false
            federated.bundles.bundles.size shouldBe Anchored.MAX_PEERS + 1
        }

        test("reach the services of another cell, but only its own control plane") {
            val current = anchoredOf()
            val peer = TrustDomain.of("peer.test")
            val federated = current.federated(mapOf(peer to listOf(rootOf())))
            federated.reaches(peer.idOf(SERVICE, ORDERS)) shouldBe true
            federated.reaches(peer.idOf(SERVICE, "control-plane")) shouldBe false
            federated.reaches(current.trustDomain.idOf(SERVICE, "control-plane")) shouldBe true
            federated.reaches(TrustDomain.of("stranger.test").idOf(SERVICE, ORDERS)) shouldBe false
        }
    }

    context("the services that decide on the trust of a service") {
        test("are those of its own trust domain alone, also under names of their own") {
            val current = anchoredOf()
            val foreign = TrustDomain.of("cell-b.test")
            val federated = current.decidedBy(setOf(RENAMED)).federated(mapOf(foreign to listOf(rootOf())))
            val names = listOf(AgentBuilder.DEFAULT_CONTROL_PLANE, AgentBuilder.DEFAULT_AUTHORITY, RENAMED)
            names.map { name -> federated.reaches(foreign.idOf(SERVICE, name)) } shouldBe List(names.size) { false }
            names.map { name -> federated.reaches(current.trustDomain.idOf(SERVICE, name)) } shouldBe
                List(names.size) { true }
            federated.reaches(foreign.idOf(SERVICE, ORDERS)) shouldBe true
            val renewed = federated.with(anchors = listOf(rootOf()), sequence = SEQUENCE + 1)
            renewed.reaches(foreign.idOf(SERVICE, RENAMED)) shouldBe false
        }
    }

    context("anchors that come with a new certificate") {
        test("are taken at the same or a higher version") {
            val current = anchoredOf()
            val offered = listOf(rootOf(), rootOf())
            current.takes(offered, SEQUENCE, isOverlapRequired = false) shouldBe true
            current.takes(offered, SEQUENCE + 1, isOverlapRequired = false) shouldBe true
            current.takes(offered, SEQUENCE - 1, isOverlapRequired = false) shouldBe false
        }

        test("are refused when there are none or more than eight") {
            val current = anchoredOf()
            val eight = List(MAX_ANCHORS) { rootOf() }
            current.takes(emptyList(), SEQUENCE, isOverlapRequired = false) shouldBe false
            current.takes(eight, SEQUENCE, isOverlapRequired = false) shouldBe true
            current.takes(eight + rootOf(), SEQUENCE, isOverlapRequired = false) shouldBe false
        }
    }

    context("anchors read without a new certificate") {
        test("must keep one of the anchors in use") {
            val current = anchoredOf()
            val kept = current.anchors + rootOf()
            current.takes(kept, SEQUENCE, isOverlapRequired = true) shouldBe true
            current.takes(listOf(rootOf()), SEQUENCE + 1, isOverlapRequired = true) shouldBe false
        }
    }

    context("the anchors that follow an offer") {
        test("are the offered ones when they are taken and the current ones otherwise") {
            val current = anchoredOf()
            val offered = current.anchors + rootOf()
            val taken = anchoredAfter(
                current = current,
                offered = offered,
                sequence = SEQUENCE + 1,
                isOverlapRequired = true,
            )
            taken.anchors shouldBe offered
            taken.sequence shouldBe SEQUENCE + 1
            val kept = anchoredAfter(
                current = current,
                offered = offered,
                sequence = SEQUENCE - 1,
                isOverlapRequired = true,
            )
            kept shouldBe current
        }
    }

    context("the refresh of the anchors") {
        test("hands on what it read, ignores what failed and waits about its interval") {
            val root = rootOf()
            val applied = mutableListOf<Long>()
            val answers = ArrayDeque(
                listOf<() -> Outcome<TrustAnchors, EnrollmentFailure>>(
                    { Outcome.Success(TrustAnchors(listOf(root), SEQUENCE)) },
                    { Outcome.Failure(EnrollmentFailure.Unreachable) },
                    { error("unreachable") },
                    { Outcome.Success(TrustAnchors(listOf(root), SEQUENCE - 1)) },
                    { Outcome.Failure(EnrollmentFailure.Unreachable) },
                    { Outcome.Failure(EnrollmentFailure.Unreachable) },
                ),
            )
            val reported = mutableListOf<EnrollmentFailure>()
            val refresh = BundleRefresh(
                fetch = { answers.removeFirst().invoke() },
                apply = { anchors ->
                    applied += anchors.sequence
                    anchors.sequence == SEQUENCE
                },
                interval = 10.minutes,
                entropy = Entropy { 0L },
                report = { failure -> reported += failure },
            )
            repeat(answers.size) { refresh.refresh() }
            applied shouldBe listOf(SEQUENCE, SEQUENCE - 1)
            reported shouldBe
                listOf(EnrollmentFailure.Unreachable, EnrollmentFailure.Unusable, EnrollmentFailure.Unreachable)
            refresh.pause() shouldBe 9.minutes
            TrustAnchors(emptyList(), 1L).toString() shouldBe "TrustAnchors(0, sequence=1)"
        }

        test("reports anchors that cannot be taken over as unusable and goes on") {
            val root = rootOf()
            val reported = mutableListOf<EnrollmentFailure>()
            val refresh = BundleRefresh(
                fetch = { Outcome.Success(TrustAnchors(listOf(root), SEQUENCE)) },
                apply = { _ -> error("the listener refuses the anchors") },
                interval = 10.minutes,
                entropy = Entropy { 0L },
                report = { failure -> reported += failure },
            )
            refresh.refresh()
            reported shouldBe listOf(EnrollmentFailure.Unusable)
        }

        test("reads again and again while it runs") {
            val reads = MutableStateFlow(0)
            val refresh = BundleRefresh(
                fetch = {
                    reads.value += 1
                    Outcome.Failure(EnrollmentFailure.Unavailable)
                },
                apply = { true },
                interval = 10.milliseconds,
                entropy = Entropy { 0L },
            )
            val running = launch { refresh.run() }
            withTimeout(10.seconds) { reads.first { count -> count >= 2 } }
            running.cancel()
        }
    }
})
