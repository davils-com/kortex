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

package com.davils.kortex.controlplane.authority

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.authority.fixture.HangingSigner
import com.davils.kortex.controlplane.authority.fixture.ORDERS
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.SERVICE
import com.davils.kortex.controlplane.authority.fixture.SilentSigner
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.authorityWith
import com.davils.kortex.controlplane.authority.fixture.issuerWith
import com.davils.kortex.controlplane.authority.fixture.issuing
import com.davils.kortex.controlplane.authority.fixture.request
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.ActionLimits
import com.davils.kortex.controlplane.authority.internal.issuance.IssuerState
import com.davils.kortex.controlplane.authority.internal.state.Unrecorded
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.core.environment
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val RANGE: String = "etcdserverpb.KV/Range"
private const val GRANT: String = "etcdserverpb.Lease/LeaseGrant"
private const val REMAINING: String = "kortex.authority.issuer.remaining"
private const val HANGS: Int = 10

private val orders: SpiffeId = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
private val waited = 9.seconds
private val left = 2.hours

private fun JoinToken.revealed(): String = text.reveal { chars -> String(chars) }

private suspend fun endingRoot(time: Ticking): Root {
    val root = rootOf(crypto = Crypto(environment { clock = time }))
    time.now = root.certificate.notAfter - left
    return root
}

class IssuingTest : FunSpec({
    context("an authority whose signer fails") {
        test("answers that it cannot act now and leaves the join token to the next instance") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val healthy = root.issuing(client)
                    val token = healthy.token(ORDERS).value()
                    val request = root.request().encoded
                    listOf(SilentSigner(root.signer), HangingSigner(root.signer)).forEach { signer ->
                        val refused = root.issuing(client, signer).enrolled(token.revealed(), request)
                        refused.failureOrNull() shouldBe AuthorityFailure.Unavailable
                    }
                    healthy.enrolled(token.revealed(), request).value().size shouldBe 1
                    val again = healthy.enrolled(token.revealed(), request)
                    again.failureOrNull() shouldBe AuthorityFailure.InvalidToken
                }
            }
        }

        test("is degraded until the signer answers again") {
            val root = rootOf()
            val state = IssuerState(
                meters = meterRegistry(),
                certificate = root.certificate,
                validity = 1.minutes,
                clock = root.crypto.environment.clock,
            )
            val silent = root.authorityWith(Unrecorded, SilentSigner(root.signer))
            val failing = root.issuerWith(silent, signed = state::signed)
            failing.issue(request = root.request(), subject = orders).failureOrNull() shouldBe
                AuthorityFailure.Unavailable
            state.health.status shouldBe HealthStatus.Degraded
            val working = root.issuerWith(root.authorityWith(Unrecorded), signed = state::signed)
            working.issue(request = root.request(), subject = orders).value().size shouldBe 1
            state.health shouldBe Health.Up
        }
    }

    context("a request that does not prove its key") {
        test("is refused as invalid") {
            val root = rootOf()
            val issuer = root.issuerWith(root.authorityWith(Unrecorded))
            val encoded = root.request().encoded.toByteArray()
            encoded[encoded.lastIndex] = encoded.last().inc()
            val forged = checkNotNull(issuer.requestOf(ByteString(encoded)))
            issuer.issue(request = forged, subject = orders).failureOrNull() shouldBe AuthorityFailure.InvalidRequest
        }
    }

    context("an authority whose own certificate ends before the ones it is to issue") {
        test("issues them until its own end and cannot act once that passed") {
            val time = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
            val root = endingRoot(time)
            val issuer = root.issuerWith(root.authorityWith(Unrecorded), validity = 12.hours)
            val chain = issuer.issue(request = root.request(), subject = orders).value()
            val issued = chain.first()
            (issued.notAfter <= root.certificate.notAfter) shouldBe true
            (issued.notAfter > root.certificate.notAfter - 1.minutes) shouldBe true
            time.now = root.certificate.notAfter
            val late = issuer.issue(request = root.request(), subject = orders)
            late.failureOrNull() shouldBe AuthorityFailure.Unavailable
        }

        test("is degraded and shows the time it has left") {
            val time = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
            val root = endingRoot(time)
            val meters = meterRegistry()

            fun stateFor(validity: Duration) = IssuerState(
                meters = meters,
                certificate = root.certificate,
                validity = validity,
                clock = time,
            )
            stateFor(left).health.status shouldBe HealthStatus.Degraded
            val families = meters.snapshot().families
            val shown = families.first { family -> family.descriptor.name.value == REMAINING }
            val point = shown.points.single() as GaugePoint
            point.value shouldBe left.inWholeSeconds.toDouble()
        }
    }

    context("an authority whose etcd does not answer") {
        test("issues within the time a renewing service waits") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val authority = root.issuing(client, limit = ActionLimits.ISSUE)
                    etcd.etcd.faults.hang(method = RANGE, times = HANGS)
                    etcd.etcd.faults.hang(method = GRANT, times = HANGS)
                    val request = root.request().encoded
                    val renewed = withTimeout(waited) { authority.renewed(request = request, subject = orders) }
                    renewed.value().size shouldBe 1
                }
            }
        }
    }
})
