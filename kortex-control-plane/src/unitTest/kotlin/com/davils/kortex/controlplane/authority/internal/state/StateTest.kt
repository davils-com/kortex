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

@file:OptIn(ExperimentalSerializationApi::class)

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.x509.RevocationReason
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.cbor.Cbor
import kotlin.time.Instant

private const val REVOKED: Int = 5

private val at: Instant = Instant.fromEpochSeconds(1_700_000_000L)

class StateTest : FunSpec({
    context("the records of an authority") {
        test("keep a revocation with and without its reason and the time of the compromise") {
            val full = Revocation(
                serialNumber = DerInteger.of(1L),
                revokedAt = at,
                reason = RevocationReason.KeyCompromise,
                invalidAt = at,
            )
            val bare = Revocation(DerInteger.of(2L), at)
            val read = listOf(full to at, bare to null).map { (revocation, end) ->
                revocationOf(
                    encoded(revocation, end),
                )
            }
            read.map { entry -> entry.revocation to entry.notAfter } shouldBe listOf(full to at, bare to null)
            numberOf(encoded(REVOKED.toLong())) shouldBe REVOKED.toLong()
            val token = tokenOf(
                encoded(WireToken(digest = byteArrayOf(1), id = "spiffe://kortex.test/service/a", expiresAt = 1L)),
            )
            token.id shouldBe "spiffe://kortex.test/service/a"
            val complete = Cbor { encodeDefaults = true }
            val wire = WireRevocation(serial = byteArrayOf(1), revokedAt = 1L)
            val plain = revocationOf(ByteString(complete.encodeToByteArray(WireRevocation.serializer(), wire)))
            plain.revocation.reason shouldBe null
            val unnamed = WireRevocation(serial = byteArrayOf(), revokedAt = 1L)
            shouldThrow<IllegalStateException> {
                revocationOf(
                    ByteString(complete.encodeToByteArray(WireRevocation.serializer(), unnamed)),
                )
            }
            val kept = WireToken(digest = byteArrayOf(1), id = "a", expiresAt = 1L)
            tokenOf(ByteString(complete.encodeToByteArray(WireToken.serializer(), kept))).id shouldBe "a"
        }

        test("are kept once each in etcd, counted on, and an own identity is recorded nowhere") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val repository = EtcdRepository(client = client, crypto = root.crypto)
                    repository.record(root.certificate) shouldBe true
                    repository.record(root.certificate) shouldBe false
                    repository.find(root.certificate.serialNumber)?.encoded shouldBe root.certificate.encoded
                    repository.find(DerInteger.of(1L)) shouldBe null
                    val revocations = (1L..REVOKED).map { serial -> Revocation(DerInteger.of(serial), at) }
                    revocations.forEach { revocation -> repository.revoke(revocation) shouldBe true }
                    repository.revoke(revocations.first()) shouldBe false
                    repository.revocation(DerInteger.of(1L)) shouldBe revocations.first()
                    repository.revocation(DerInteger.of(REVOKED + 1L)) shouldBe null
                    repository.revocations().size shouldBe REVOKED
                    listOf(repository.nextCrlNumber(), repository.nextCrlNumber()) shouldBe listOf(1L, 2L)
                }
            }
            Unrecorded.record(root.certificate) shouldBe true
            Unrecorded.find(DerInteger.of(1L)) shouldBe null
            Unrecorded.revoke(Revocation(DerInteger.of(1L), at)) shouldBe false
            Unrecorded.revocation(DerInteger.of(1L)) shouldBe null
            Unrecorded.revocations() shouldBe emptyList()
            shouldThrow<IllegalStateException> { Unrecorded.nextCrlNumber() }
        }
    }
})
