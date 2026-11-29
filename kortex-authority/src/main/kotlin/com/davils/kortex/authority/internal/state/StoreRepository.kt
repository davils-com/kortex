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

package com.davils.kortex.authority.internal.state

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.Limits
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.get
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.primitive.Crypto
import com.davils.krypt.x509.Certificate
import com.davils.krypt.x509.Certificates
import kotlinx.io.bytestring.ByteString

private const val MAX_ATTEMPTS: Int = 16

internal class StoreRepository(
    private val client: StoreClient,
    crypto: Crypto,
    private val pageSize: Int = Limits.MAX_RANGE_LIMIT,
) : AuthorityRepository {
    private val certificates: Certificates = Certificates(crypto)

    override suspend fun record(certificate: Certificate): Boolean =
        created(key = Paths.certificate(certificate.serialNumber), value = certificate.encoded)

    override suspend fun find(serialNumber: DerInteger): Certificate? {
        val found = client.get(Paths.certificate(serialNumber)).orThrow() ?: return null
        return certificates.decode(found.value).getOrNull()
    }

    override suspend fun revoke(revocation: Revocation): Boolean =
        created(key = Paths.revocation(revocation.serialNumber), value = encoded(revocation))

    override suspend fun revocation(serialNumber: DerInteger): Revocation? {
        val found = client.get(Paths.revocation(serialNumber))
        return found.orThrow()?.let { kept -> revocationOf(kept.value) }
    }

    override suspend fun revocations(): List<Revocation> = stored().map { found -> revocationOf(found.value) }

    override suspend fun nextCrlNumber(): Long {
        repeat(MAX_ATTEMPTS) {
            val found = client.get(Paths.crlNumber).orThrow()
            val next = (found?.let { known -> numberOf(known.value) } ?: 0L) + 1L
            val compare = found?.let { known ->
                Compare.ModRevision(
                    Paths.crlNumber,
                    Comparison.Equal,
                    known.modRevision,
                )
            }
                ?: Compare.CreateRevision(Paths.crlNumber, Comparison.Equal, Revision.NONE)
            val txn = Txn(compares = listOf(compare), success = listOf(Operation.Put(Paths.crlNumber, encoded(next))))
            val written = client.txn(txn).orThrow()
            if (written.isSucceeded) return next
        }
        error("The number of the revocation list was taken $MAX_ATTEMPTS times in a row")
    }

    private suspend fun created(key: Key, value: ByteString): Boolean {
        val absent = Compare.CreateRevision(key, Comparison.Equal, Revision.NONE)
        val txn = Txn(compares = listOf(absent), success = listOf(Operation.Put(key, value)))
        return client.txn(txn).orThrow().isSucceeded
    }

    private suspend fun stored(): List<KeyValue> {
        val found = mutableListOf<KeyValue>()
        var start = Paths.revocations
        var isMore = true
        while (isMore) {
            val range = KeyRange.Between(start = start, end = Paths.revocationsEnd)
            val page = client.range(Operation.Range(range = range, limit = pageSize)).orThrow()
            found += page.values
            isMore = page.isMore
            start = page.values.lastOrNull()?.let { last -> afterOf(last.key) } ?: start
        }
        return found
    }

    private fun afterOf(key: Key): Key = Key(ByteString(key.bytes.toByteArray() + 0))
}

internal fun <T> Outcome<T, StoreFailure>.orThrow(): T = when (this) {
    is Outcome.Success -> value
    is Outcome.Failure -> error("The store of the authority failed with $failure")
}
