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

import com.davils.kortex.controlplane.authority.AuthorityEvent
import com.davils.kortex.controlplane.authority.fixture.ORDERS
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.SERVICE
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.issuance.Issuer
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.core.algorithm.KeyType
import com.davils.krypt.core.environment
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.spiffe.SpiffeId
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.request.CertificationRequests
import com.davils.kvant.core.EtcdClient
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val PAYMENTS: String = "payments"

private val validity: Duration = 1.hours
private val retention: Duration = 10.minutes
private val patience: Duration = 5.seconds
private val poll: Duration = 10.milliseconds
private val orders: SpiffeId = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
private val payments: SpiffeId = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, PAYMENTS)

private fun authorityOf(root: Root, client: EtcdClient): CertificateAuthority = CertificateAuthority(
    crypto = root.crypto,
    certificate = root.certificate,
    signer = root.signer,
    repository = EtcdRepository(client = client, crypto = root.crypto, retention = retention),
)

private suspend fun issuedBy(root: Root, authority: CertificateAuthority): Certificate {
    val issuer = Issuer(crypto = root.crypto, authority = authority, chain = emptyList(), validity = validity)
    val pair = root.crypto.keys.generate(KeyType.P256)
    val request = CertificationRequests(root.crypto).create(root.crypto.signatures.signer(pair.privateKey)) { }
    val issued = issuer.issue(request = request, subject = orders)
    return issued.value().first()
}

private suspend fun BrokenEtcd.keys(): List<String> {
    val found = kv.get("/kortex/authority/".encodeToByteString()) { prefix() }
    return found.kvs.map { kept -> kept.key.toString() }
}

private suspend fun BrokenEtcd.awaitEmpty() {
    withTimeout(patience) {
        while (keys().isNotEmpty()) delay(poll)
    }
}

class RetentionTest : FunSpec({
    context("what an authority keeps in etcd") {
        test("goes once the certificate it is about expired, and the certificate is revocable until then") {
            val root = rootOf()
            val time = TestTimeSource()
            withMemoryEtcd(timeSource = time) { etcd ->
                etcd.withClient { client ->
                    val authority = authorityOf(root, client)
                    val certificate = issuedBy(root, authority)
                    val repository = EtcdRepository(client = client, crypto = root.crypto, retention = retention)
                    time += validity - 1.minutes
                    repository.find(certificate.serialNumber) shouldBe certificate
                    authority.revoke(certificate.serialNumber).value()
                    repository.revocations().map { revoked -> revoked.serialNumber } shouldBe
                        listOf(certificate.serialNumber)
                    time += validity + retention + 1.minutes
                    client.awaitEmpty()
                }
            }
        }

        test("holds nothing of a certificate that expired before it was recorded") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val later = Crypto(environment { clock = Ticking(root.certificate.notAfter + 1.seconds) })
                    EtcdRepository(client = client, crypto = later).record(root.certificate) shouldBe true
                    client.keys().shouldBeEmpty()
                }
            }
        }

        test("leaves no lease behind when the record cannot be written") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val repository = EtcdRepository(client = client, crypto = root.crypto)
                    repository.record(root.certificate) shouldBe true
                    repository.record(root.certificate) shouldBe false
                    client.leases.leases().size shouldBe 1
                }
            }
        }
    }

    context("the certificates of one service") {
        test("are refused past the limit, which is reported once, while another service still gets one") {
            val root = rootOf()
            val time = TestTimeSource()
            withMemoryEtcd(timeSource = time) { etcd ->
                etcd.withClient { client ->
                    val events = mutableListOf<AuthorityEvent>()
                    val quota = IssuedQuota(client = client, maxCertificates = 1, report = events::add)
                    val authority = authorityOf(root, client)
                    quota.isExhausted(orders) shouldBe false
                    issuedBy(root, authority)
                    quota.isExhausted(orders) shouldBe true
                    quota.isExhausted(orders) shouldBe true
                    quota.isExhausted(payments) shouldBe false
                    client.failing = setOf("range")
                    quota.isExhausted(orders) shouldBe false
                    client.failing = emptySet()
                    events.map(AuthorityEvent::toString) shouldBe
                        listOf("CertificateLimitReached(${orders.text}, limit=1)")
                    time += validity + retention + 1.minutes
                    client.awaitEmpty()
                    quota.isExhausted(orders) shouldBe false
                }
            }
        }
    }
})
