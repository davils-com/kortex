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
import com.davils.kortex.controlplane.authority.AuthorityConfiguration
import com.davils.kortex.controlplane.authority.AuthorityEvent
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kortex.controlplane.authority.internal.state.coordinated
import com.davils.kortex.controlplane.authority.internal.state.encoded
import com.davils.kortex.controlplane.authority.internal.state.orThrow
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
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.bytestring.ByteString
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val BEATS: Int = 3

private const val MAX_DOUBLINGS: Int = 10

private val longestPause: Duration = 1.minutes
private val shortestLimit: Duration = 10.seconds

internal class Publisher(
    private val client: EtcdClient,
    authority: CertificateAuthority,
    private val configuration: AuthorityConfiguration,
    private val timeSource: TimeSource.WithComparableMarks,
    private val store: EtcdRepository = EtcdRepository(client = client, crypto = authority.crypto),
    private val limit: Duration = maxOf(a = configuration.leadership, b = shortestLimit),
    private val report: (AuthorityEvent) -> Unit = {},
) {
    private val issuance = ListIssuance(authority = authority, store = store, validity = configuration.crlValidity)
    private val beat = configuration.leadership / BEATS

    @Volatile
    private var failures = 0

    suspend fun run() {
        while (true) {
            attempted { campaign() }.onFailure { failed(AuthorityEvent.RevocationListFailed.NOT_WRITTEN) }
            delay(pauseOf(failures))
        }
    }

    private fun pauseOf(failed: Int): Duration =
        (beat * (1 shl failed.coerceAtMost(MAX_DOUBLINGS))).coerceAtMost(maxOf(a = beat, b = longestPause))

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
            val leading = launch { publishing(key, revision) }
            val watching = launch {
                session.awaitDone()
                leading.cancel()
            }
            leading.join()
            watching.cancel()
        }
    }

    private suspend fun publishing(key: ByteString, revision: Long) {
        var published: ComparableTimeMark? = null
        var isLeading = true
        while (isLeading) {
            val isDue = published?.let { mark -> mark.elapsedNow() >= configuration.crlInterval } != false
            if (isDue) {
                isLeading = publish(key, revision)
                published = timeSource.markNow()
            }
            if (isLeading) delay(beat)
        }
    }

    private suspend fun publish(key: ByteString, revision: Long): Boolean {
        val issuing = attempted { withTimeoutOrNull(limit) { issuance.issue() } }
        val issued = issuing.getOrNull()
        val writing = attempted { issued?.let { list -> write(list, key, revision) } }
        val reason = AuthorityEvent.RevocationListFailed.TIMEOUT.takeIf { issuing.isSuccess && issued == null }
            ?: AuthorityEvent.RevocationListFailed.NOT_ISSUED.takeIf { issuing.isFailure }
            ?: AuthorityEvent.RevocationListFailed.NOT_WRITTEN.takeIf { writing.isFailure }
        reason?.let(::failed)
        val isWritten = writing.getOrNull() == true
        issued?.takeIf { isWritten }?.let { list -> published(list) }
        return isWritten
    }

    private suspend fun write(issued: IssuedList, key: ByteString, revision: Long): Boolean = attempt {
        client.kv.txn {
            whenever { createRevision(key) eq revision }
            then {
                put(key = Paths.crl, value = issued.list.encoded)
                put(key = Paths.crlExpiry, value = encoded(issued.expiresAt.epochSeconds))
            }
        }
    }.orThrow().isSucceeded

    private fun failed(reason: String) {
        failures += 1
        report(AuthorityEvent.RevocationListFailed(reason = reason, attempt = failures))
    }

    private suspend fun published(issued: IssuedList) {
        failures = 0
        report(
            AuthorityEvent.RevocationListPublished(
                entries = issued.list.entries.size,
                unreadable = issued.unreadable,
                expiresAt = issued.expiresAt,
            ),
        )
        attempted { store.forget(issued.expired) }
    }
}
