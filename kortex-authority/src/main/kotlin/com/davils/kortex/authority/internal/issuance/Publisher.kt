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

package com.davils.kortex.authority.internal.issuance

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.authority.AuthorityConfiguration
import com.davils.kortex.authority.internal.state.Paths
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.Txn
import com.davils.krypt.authority.CertificateAuthority
import kotlinx.coroutines.delay
import kotlinx.io.bytestring.ByteString
import kotlin.time.ComparableTimeMark
import kotlin.time.TimeSource

private const val BEATS: Int = 3

internal class Publisher(
    private val client: StoreClient,
    private val authority: CertificateAuthority,
    private val configuration: AuthorityConfiguration,
    private val timeSource: TimeSource.WithComparableMarks,
    private val member: ByteString,
) {
    private val beat = configuration.leadership / BEATS

    suspend fun run() {
        while (true) {
            val lease = elected()
            lease?.let { held -> lead(held) }
            delay(beat)
        }
    }

    private suspend fun elected(): LeaseId? {
        val lease = client.grant(configuration.leadership).getOrNull() ?: return null
        val vacant = Compare.CreateRevision(Paths.leader, Comparison.Equal, Revision.NONE)
        val claim = Operation.Put(key = Paths.leader, value = member, lease = lease.id)
        val txn = Txn(compares = listOf(vacant), success = listOf(claim))
        val claimed = client.txn(txn).getOrNull()
        val isElected = claimed?.isSucceeded == true
        if (!isElected) client.revoke(lease.id)
        return lease.id.takeIf { isElected }
    }

    private suspend fun lead(lease: LeaseId) {
        var published: ComparableTimeMark? = null
        while (client.keepAlive(lease).getOrNull() != null) {
            val isDue = published?.let { mark -> mark.elapsedNow() >= configuration.crlInterval } != false
            if (isDue && publish()) published = timeSource.markNow()
            delay(beat)
        }
    }

    private suspend fun publish(): Boolean {
        val list = attempted { authority.revocationList(configuration.crlValidity) }.getOrNull() ?: return false
        val fenced = Compare.Value(Paths.leader, Comparison.Equal, member)
        val write = Operation.Put(key = Paths.crl, value = list.encoded)
        return client.txn(Txn(compares = listOf(fenced), success = listOf(write))).getOrNull()?.isSucceeded == true
    }
}
