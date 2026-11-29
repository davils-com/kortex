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

package com.davils.kortex.fixture.pki

import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.store.AuthorityRepository
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.x509.Certificate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class MemoryRepository : AuthorityRepository {
    private val lock = Mutex()
    private val issued: MutableList<Certificate> = mutableListOf()
    private val revoked: MutableList<Revocation> = mutableListOf()
    private var crlNumber: Long = 0L

    override suspend fun record(certificate: Certificate): Boolean = lock.withLock {
        val isNew = issued.none { found -> found.serialNumber == certificate.serialNumber }
        if (isNew) issued += certificate
        isNew
    }

    override suspend fun find(serialNumber: DerInteger): Certificate? =
        lock.withLock { issued.firstOrNull { found -> found.serialNumber == serialNumber } }

    override suspend fun revoke(revocation: Revocation): Boolean = lock.withLock {
        val isNew = revoked.none { found -> found.serialNumber == revocation.serialNumber }
        if (isNew) revoked += revocation
        isNew
    }

    override suspend fun revocation(serialNumber: DerInteger): Revocation? =
        lock.withLock { revoked.firstOrNull { found -> found.serialNumber == serialNumber } }

    override suspend fun revocations(): List<Revocation> = lock.withLock { revoked.toList() }

    override suspend fun nextCrlNumber(): Long = lock.withLock {
        crlNumber += 1
        crlNumber
    }
}
