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

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.authority.fixture.ORDERS
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.SERVICE
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.authorityWith
import com.davils.kortex.controlplane.authority.fixture.issuerWith
import com.davils.kortex.controlplane.authority.fixture.issuing
import com.davils.kortex.controlplane.authority.fixture.request
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.Unrecorded
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.spiffe.TrustDomain
import com.davils.krypt.x509.Certificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private suspend fun Root.unrecorded(): Certificate {
    val subject = TrustDomain.of(TRUST_DOMAIN).idOf(SERVICE, ORDERS)
    val issued = issuerWith(authorityWith(Unrecorded)).issue(request = request(), subject = subject)
    return issued.value().first()
}

class RevocationTest : FunSpec({
    context("a certificate the authority lost its record of") {
        test("is revoked with the certificate itself, once, and not with its serial number") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val repository = EtcdRepository(client = client, crypto = root.crypto)
                    val authority = root.issuing(client)
                    val lost = root.unrecorded()
                    authority.revoke(lost.serialNumber).failureOrNull() shouldBe AuthorityFailure.NotRevocable
                    client.isBroken = true
                    authority.revoke(lost).failureOrNull() shouldBe AuthorityFailure.Unavailable
                    client.isBroken = false
                    authority.revoke(lost).value() shouldBe Unit
                    val revoked = repository.revocations()
                    revoked.map { revocation -> revocation.serialNumber } shouldBe listOf(lost.serialNumber)
                    authority.revoke(lost).failureOrNull() shouldBe AuthorityFailure.NotRevocable
                }
            }
        }

        test("stays unknown when another key signed it, even one of an authority with the same name") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val repository = EtcdRepository(client = client, crypto = root.crypto)
                    val authority = root.issuing(client)
                    val foreign = rootOf().unrecorded()
                    authority.revoke(foreign).failureOrNull() shouldBe AuthorityFailure.NotRevocable
                    authority.revoke(root.certificate).failureOrNull() shouldBe AuthorityFailure.NotRevocable
                    repository.find(foreign.serialNumber) shouldBe null
                    repository.revocations() shouldBe emptyList()
                }
            }
        }
    }
})
