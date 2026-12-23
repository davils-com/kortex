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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.kv.KeyValue
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.io.bytestring.ByteString

private const val MAX_ATTEMPTS: Int = 16
private const val ABSENT: Long = 0L

internal class EtcdRepository(
    private val client: EtcdClient,
    crypto: Crypto,
    private val pageSize: Int = StateLimits.PAGE_SIZE,
    private val maxRevocations: Int = StateLimits.MAX_REVOCATIONS,
) : AuthorityRepository {
    private val certificates: Certificates = Certificates(crypto)

    override suspend fun record(certificate: Certificate): Boolean =
        created(key = Paths.certificate(certificate.serialNumber), value = certificate.encoded)

    override suspend fun find(serialNumber: DerInteger): Certificate? {
        val found = read(Paths.certificate(serialNumber)) ?: return null
        return certificates.decode(found.value).getOrNull()
    }

    override suspend fun revoke(revocation: Revocation): Boolean =
        created(key = Paths.revocation(revocation.serialNumber), value = encoded(revocation))

    override suspend fun revocation(serialNumber: DerInteger): Revocation? =
        read(Paths.revocation(serialNumber))?.let { kept -> revocationOf(kept.value) }

    override suspend fun revocations(): List<Revocation> = stored().map { found -> revocationOf(found.value) }

    override suspend fun nextCrlNumber(): Long {
        repeat(MAX_ATTEMPTS) {
            val found = read(Paths.crlNumber)
            val next = (found?.let { known -> numberOf(known.value) } ?: 0L) + 1L
            val written = attempt {
                client.kv.txn {
                    whenever {
                        if (found == null) createRevision(Paths.crlNumber) eq ABSENT
                        found?.let { known -> modRevision(Paths.crlNumber) eq known.modRevision }
                    }
                    then { put(key = Paths.crlNumber, value = encoded(next)) }
                }
            }.orThrow()
            if (written.isSucceeded) return next
        }
        error("The number of the revocation list was taken $MAX_ATTEMPTS times in a row")
    }

    private suspend fun read(key: ByteString): KeyValue? = attempt {
        client.kv
            .get(key)
            .kvs
            .firstOrNull()
    }.orThrow()

    private suspend fun created(key: ByteString, value: ByteString): Boolean {
        val written = attempt {
            client.kv.txn {
                whenever { createRevision(key) eq ABSENT }
                then { put(key, value) }
            }
        }
        return written.orThrow().isSucceeded
    }

    private suspend fun stored(): List<KeyValue> {
        val size = pageSize
        val listed = attempt {
            val values = client.kv.list(Paths.revocations) { pageSize = size }
            val bounded = values.take(maxRevocations + 1)
            bounded.toList()
        }.orThrow()
        check(listed.size <= maxRevocations) { "The authority keeps more than $maxRevocations revocations" }
        return listed
    }
}

internal fun <T> Outcome<T, EtcdFailure>.orThrow(): T = when (this) {
    is Outcome.Success -> value
    is Outcome.Failure -> error("etcd failed for the authority with $failure")
}
