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

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import com.davils.krypt.x509.name.GeneralName
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.attempt
import com.davils.kvant.core.kv.KeyValue
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.io.bytestring.ByteString
import kotlin.time.Duration
import kotlin.time.Instant

private const val MAX_ATTEMPTS: Int = 16
private const val ABSENT: Long = 0L
private const val NO_LEASE: Long = 0L

internal class EtcdRepository(
    private val client: EtcdClient,
    private val crypto: Crypto,
    private val pageSize: Int = StateLimits.PAGE_SIZE,
    private val maxRevocations: Int = StateLimits.MAX_REVOCATIONS,
    private val retention: Duration = StateLimits.RETENTION,
) : AuthorityRepository {
    private val certificates: Certificates = Certificates(crypto)

    override suspend fun record(certificate: Certificate): Boolean {
        val lifetime = lifetimeOf(certificate)
        val serial = certificate.serialNumber
        val names = certificate.extensions.subjectAlternativeNames
        val holder = names.filterIsInstance<GeneralName.Uri>().firstOrNull()
        val marker = holder?.let { name -> Paths.issued(id = name.uri, serial = serial) }
        return !lifetime.isPositive() ||
            created(
                entries = mapOf(Paths.certificate(serial) to certificate.encoded) + marked(marker),
                lifetime = lifetime + retention,
            )
    }

    override suspend fun find(serialNumber: DerInteger): Certificate? {
        val found = read(Paths.certificate(serialNumber)) ?: return null
        return certificates.decode(found.value).getOrNull()
    }

    override suspend fun revoke(revocation: Revocation): Boolean {
        val certificate = find(revocation.serialNumber)
        val lifetime = certificate?.let(::lifetimeOf)
        return created(
            entries = mapOf(Paths.revocation(revocation.serialNumber) to encoded(revocation, certificate?.notAfter)),
            lifetime = lifetime?.let { remaining -> remaining.coerceAtLeast(Duration.ZERO) + retention },
        )
    }

    override suspend fun revocation(serialNumber: DerInteger): Revocation? =
        read(Paths.revocation(serialNumber))?.let { kept -> revocationOf(kept.value).revocation }

    override suspend fun revocations(): List<Revocation> = kept().entries.map { kept -> kept.revocation }

    suspend fun kept(): KeptRevocations {
        val stored = stored()
        val readable = stored.associateWith { found -> attempted { revocationOf(found.value) }.getOrNull() }
        val now = crypto.wholeNow()
        val entries = readable.mapNotNull { (found, kept) -> kept ?: unreadableOf(found.key, now) }
        return KeptRevocations(entries = entries, unreadable = readable.values.count { kept -> kept == null })
    }

    suspend fun forget(serialNumbers: List<DerInteger>) {
        serialNumbers.chunked(StateLimits.MAX_FORGOTTEN).forEach { chunk ->
            val keys = chunk.map(Paths::revocation)
            val deleted = attempt { client.kv.txn { then { keys.forEach { key -> delete(key) } } } }
            deleted.orThrow()
        }
    }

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

    private suspend fun unreadableOf(key: ByteString, now: Instant): KeptRevocation? {
        val serial = Paths.revokedOf(key)
        return serial?.let { found ->
            KeptRevocation(revocation = Revocation(serialNumber = found, revokedAt = now), notAfter = null)
        }
    }

    private suspend fun read(key: ByteString): KeyValue? = attempt {
        client.kv
            .get(key)
            .kvs
            .firstOrNull()
    }.orThrow()

    private fun lifetimeOf(certificate: Certificate): Duration = certificate.notAfter - crypto.environment.clock.now()

    private fun marked(marker: ByteString?): Map<ByteString, ByteString> =
        listOfNotNull(marker).associateWith { _ -> ByteString() }

    private suspend fun created(entries: Map<ByteString, ByteString>, lifetime: Duration?): Boolean {
        val lease = lifetime?.let { ttl -> attempt { client.leases.grant(ttl) }.orThrow().id } ?: NO_LEASE
        val written = attempt {
            client.kv.txn {
                whenever { createRevision(entries.keys.first()) eq ABSENT }
                then { entries.forEach { (key, value) -> put(key, value) { this.lease = lease } } }
            }
        }
        val isKept = written.getOrNull()?.isSucceeded == true
        if (!isKept && lease != NO_LEASE) attempt { client.leases.revoke(lease) }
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
