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
import com.davils.kortex.controlplane.authority.internal.ActionLimits
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.x509.Certificate
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration

internal class JournaledRepository(
    private val inner: AuthorityRepository,
    private val pause: Duration,
    capacity: Int = MAX_PENDING_RECORDS,
    private val limit: Duration = ActionLimits.RECORD,
) : AuthorityRepository by inner {
    private val journal: Channel<Certificate> = Channel(capacity)

    override suspend fun record(certificate: Certificate): Boolean {
        val written = attempted { withTimeoutOrNull(limit) { inner.record(certificate) } }
        return written.getOrNull() ?: journal.trySend(certificate).isSuccess
    }

    override suspend fun find(serialNumber: DerInteger): Certificate? = inner.find(serialNumber)

    override suspend fun revoke(revocation: Revocation): Boolean = inner.revoke(revocation)

    suspend fun flush(): Nothing {
        while (true) {
            val certificate = journal.receive()
            while (attempted { inner.record(certificate) }.isFailure) delay(pause)
        }
    }

    companion object {
        const val MAX_PENDING_RECORDS: Int = 10_000
    }
}
