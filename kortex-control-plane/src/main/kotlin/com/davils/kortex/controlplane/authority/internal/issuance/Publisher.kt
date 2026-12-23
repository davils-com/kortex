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

package com.davils.kortex.controlplane.authority.internal.issuance

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.authority.AuthorityConfiguration
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kortex.controlplane.authority.internal.state.coordinated
import com.davils.krypt.authority.CertificateAuthority
import com.davils.kvant.concurrency.Session
import com.davils.kvant.concurrency.lock.mutex
import com.davils.kvant.concurrency.session
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.attempt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.bytestring.ByteString
import kotlin.time.ComparableTimeMark
import kotlin.time.TimeSource

private const val BEATS: Int = 3

internal class Publisher(
    private val client: EtcdClient,
    private val authority: CertificateAuthority,
    private val configuration: AuthorityConfiguration,
    private val timeSource: TimeSource.WithComparableMarks,
) {
    private val beat = configuration.leadership / BEATS

    suspend fun run() {
        while (true) {
            campaign()
            delay(beat)
        }
    }

    private suspend fun campaign() {
        coordinated {
            coroutineScope {
                val session = client.session(this) { ttl = configuration.leadership }
                try {
                    val mutex = session.mutex(Paths.LEADER)
                    mutex.lock()
                    lead(session = session, key = mutex.key, revision = mutex.revision)
                } finally {
                    withContext(NonCancellable) { coordinated { session.close() } }
                }
            }
        }
    }

    private suspend fun lead(session: Session, key: ByteString, revision: Long) {
        coroutineScope {
            val leading = launch {
                var published: ComparableTimeMark? = null
                while (true) {
                    val isDue = published?.let { mark -> mark.elapsedNow() >= configuration.crlInterval } != false
                    if (isDue && publish(key, revision)) published = timeSource.markNow()
                    delay(beat)
                }
            }
            session.awaitDone()
            leading.cancel()
        }
    }

    private suspend fun publish(key: ByteString, revision: Long): Boolean {
        val list = attempted { authority.revocationList(configuration.crlValidity) }.getOrNull() ?: return false
        val written = attempt {
            client.kv.txn {
                whenever { createRevision(key) eq revision }
                then { put(key = Paths.crl, value = list.encoded) }
            }
        }
        return written.getOrNull()?.isSucceeded == true
    }
}
