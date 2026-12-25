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

import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.controlplane.authority.AuthorityBuilder
import com.davils.kortex.controlplane.authority.AuthorityConfiguration
import com.davils.kortex.controlplane.authority.AuthorityEvent
import com.davils.kortex.controlplane.authority.fixture.HangingSigner
import com.davils.kortex.controlplane.authority.fixture.Root
import com.davils.kortex.controlplane.authority.fixture.SilentSigner
import com.davils.kortex.controlplane.authority.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.authority.fixture.rootOf
import com.davils.kortex.controlplane.authority.fixture.value
import com.davils.kortex.controlplane.authority.internal.log
import com.davils.kortex.controlplane.authority.internal.state.EtcdRepository
import com.davils.kortex.controlplane.authority.internal.state.Paths
import com.davils.kortex.controlplane.authority.internal.state.StateLimits
import com.davils.kortex.controlplane.authority.internal.state.encoded
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.authority.CertificateAuthority
import com.davils.krypt.authority.store.Revocation
import com.davils.krypt.primitive.signature.Signer
import com.davils.krypt.x509.RevocationReason
import com.davils.krypt.x509.X509Limits
import com.davils.krypt.x509.crl.RevocationList
import com.davils.krypt.x509.crl.RevocationLists
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.kv.KeyValueStore
import com.davils.kvant.core.txn.TxnBuilder
import com.davils.kvant.core.txn.TxnResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.io.bytestring.encodeToByteString
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 60_000L
private const val REVOKED: Int = 10_000
private const val SERIAL: Long = 1_000_000_000_000L

private fun serialOf(number: Int): DerInteger = DerInteger.of(SERIAL + number)

private fun configurationOf(root: Root): AuthorityConfiguration {
    val builder = AuthorityBuilder()
    builder.crypto = root.crypto
    builder.certificate = root.certificate
    builder.signer = root.signer
    builder.trustDomain = TRUST_DOMAIN
    builder.crlInterval = 1.seconds
    builder.leadership = 2.seconds
    return builder.build()
}

private fun publisherOf(
    root: Root,
    client: EtcdClient,
    signer: Signer = root.signer,
    limit: Duration = 5.seconds,
    report: (AuthorityEvent) -> Unit = {},
): Publisher {
    val repository = EtcdRepository(client = client, crypto = root.crypto)
    val authority = CertificateAuthority(
        crypto = root.crypto,
        certificate = root.certificate,
        signer = signer,
        repository = repository,
    )
    return Publisher(
        client = client,
        authority = authority,
        configuration = configurationOf(root),
        timeSource = TimeSource.Monotonic,
        limit = limit,
        report = report,
    )
}

private fun refusingList(inner: EtcdClient): EtcdClient = object : EtcdClient by inner {
    private var isRefused: Boolean = false

    override val kv: KeyValueStore = object : KeyValueStore by inner.kv {
        override suspend fun txn(configure: TxnBuilder.() -> Unit): TxnResult {
            val numbers = inner.kv.get(Paths.crlNumber).kvs
            val isPassed = isRefused || numbers.isEmpty()
            if (isPassed) return inner.kv.txn(configure)
            isRefused = true
            throw EtcdException(EtcdFailure.Unreachable)
        }
    }
}

private suspend fun BrokenEtcd.revoke(serials: List<DerInteger>, at: Instant, notAfter: Instant) {
    serials.chunked(StateLimits.MAX_FORGOTTEN).forEach { chunk ->
        kv.txn {
            then {
                chunk.forEach { serial ->
                    val revocation = Revocation(
                        serialNumber = serial,
                        revokedAt = at,
                        reason = RevocationReason.KeyCompromise,
                    )
                    put(key = Paths.revocation(serial), value = encoded(revocation, notAfter))
                }
            }
        }
    }
}

private suspend fun BrokenEtcd.published(root: Root): RevocationList? {
    val lists = RevocationLists(root.crypto, X509Limits(maximumBytes = StateLimits.MAX_LIST_BYTES))
    val found = kv.get(Paths.crl).kvs
    return found.firstOrNull()?.let { kept -> lists.decode(kept.value).value() }
}

private suspend fun running(publisher: Publisher, block: suspend () -> Unit) = coroutineScope {
    val job = launch { publisher.run() }
    block()
    job.cancelAndJoin()
}

class PublisherTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the revocation list of an authority") {
        test("names ten thousand valid revoked certificates") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val now = Clock.System.now()
                    client.revoke(serials = (1..REVOKED).map(::serialOf), at = now, notAfter = now + 1.hours)
                    coroutineScope {
                        running(publisherOf(root, client)) {
                            awaitThat { client.published(root)?.run { entries.size } == REVOKED }
                        }
                    }
                }
            }
        }

        test("names a revoked certificate once more after it expired and drops it from the next one") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val now = Clock.System.now()
                    client.revoke(serials = listOf(serialOf(1)), at = now, notAfter = now - 1.seconds)
                    client.revoke(serials = listOf(serialOf(2)), at = now, notAfter = now + 1.hours)
                    val events = CopyOnWriteArrayList<AuthorityEvent>()
                    coroutineScope {
                        running(publisherOf(root, client, report = events::add)) {
                            awaitThat { events.size == 2 }
                        }
                    }
                    val published = events.filterIsInstance<AuthorityEvent.RevocationListPublished>()
                    published.map { event -> event.entries } shouldBe listOf(2, 1)
                    val list = checkNotNull(client.published(root))
                    list.find(serialOf(2)) shouldBe list.entries.single()
                }
            }
        }

        test("names a certificate whose revocation cannot be read and tells how many there are") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val garbage = "garbage".encodeToByteString()
                    client.kv.put(key = Paths.revocation(serialOf(1)), value = garbage)
                    client.kv.put(key = "/kortex/authority/revoked/unnamed".encodeToByteString(), value = garbage)
                    val events = CopyOnWriteArrayList<AuthorityEvent>()
                    coroutineScope {
                        running(publisherOf(root, client, report = events::add)) { awaitThat { events.isNotEmpty() } }
                    }
                    val published = events.first().shouldBeInstanceOf<AuthorityEvent.RevocationListPublished>()
                    listOf(published.entries, published.unreadable) shouldBe listOf(1, 2)
                    val list = checkNotNull(client.published(root))
                    list.entries.map { entry -> entry.serialNumber } shouldBe listOf(serialOf(1))
                }
            }
        }

        test("is published by another instance while the signer of the leader hangs, and the failure is told") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val events = CopyOnWriteArrayList<AuthorityEvent>()
                    val hanging = publisherOf(
                        root = root,
                        client = client,
                        signer = HangingSigner(root.signer),
                        limit = 500.milliseconds,
                        report = events::add,
                    )
                    coroutineScope {
                        running(hanging) {
                            awaitThat {
                                client.kv
                                    .get(Paths.crlNumber)
                                    .kvs
                                    .isNotEmpty()
                            }
                            running(publisherOf(root, client)) { awaitThat { client.published(root) != null } }
                        }
                    }
                    events.first().toString() shouldBe "RevocationListFailed(timeout, attempt=1)"
                }
            }
        }

        test("that no instance may publish is told, since etcd refuses every one of them the leadership") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val events = CopyOnWriteArrayList<AuthorityEvent>()
                    client.failing = setOf("txn")
                    running(publisherOf(root, client, report = events::add)) {
                        awaitThat { events.isNotEmpty() }
                        client.failing = emptySet()
                        awaitThat { client.published(root) != null }
                    }
                    events.first().toString() shouldBe "RevocationListFailed(not-written, attempt=1)"
                }
            }
        }

        test("that cannot be written is told, and published once etcd takes it again") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val events = CopyOnWriteArrayList<AuthorityEvent>()
                    val publisher = publisherOf(root = root, client = refusingList(client), report = events::add)
                    coroutineScope { running(publisher) { awaitThat { events.size == 2 } } }
                    events.first().toString() shouldBe "RevocationListFailed(not-written, attempt=1)"
                    events.last().shouldBeInstanceOf<AuthorityEvent.RevocationListPublished>()
                    client.published(root)?.run { entries.size } shouldBe 0
                }
            }
        }

        test("that cannot be signed is told with every attempt") {
            val root = rootOf()
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val events = CopyOnWriteArrayList<AuthorityEvent>()
                    val silent = publisherOf(
                        root = root,
                        client = client,
                        signer = SilentSigner(root.signer),
                        report = events::add,
                    )
                    coroutineScope { running(silent) { awaitThat { events.size == 2 } } }
                    events.map(AuthorityEvent::toString) shouldBe
                        listOf(
                            "RevocationListFailed(not-issued, attempt=1)",
                            "RevocationListFailed(not-issued, attempt=2)",
                        )
                }
            }
        }
    }

    context("the health of the published list") {
        test("is degraded once the list expired, and once none was published for a while") {
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    val now = Clock.System.now()
                    val fresh = PublishedList(client = client, clock = Clock.System)
                    fresh.refresh()
                    fresh.health.status shouldBe HealthStatus.Up
                    val late = PublishedList(client = client, clock = Ticking(now))
                    client.kv.put(key = Paths.crlExpiry, value = encoded((now - 1.minutes).epochSeconds))
                    late.refresh()
                    late.health.status shouldBe HealthStatus.Degraded
                    client.kv.put(key = Paths.crlExpiry, value = "garbage".encodeToByteString())
                    late.refresh()
                    late.health.status shouldBe HealthStatus.Degraded
                }
            }
        }
    }

    context("the log of the revocation lists") {
        test("writes a list as information, revocations it cannot read as a warning and a failure as an error") {
            val logs = Logs()
            val end = Clock.System.now()
            logs.log(AuthorityEvent.RevocationListPublished(entries = 1, unreadable = 0, expiresAt = end))
            logs.log(AuthorityEvent.RevocationListPublished(entries = 1, unreadable = 1, expiresAt = end))
            logs.log(AuthorityEvent.RevocationListFailed(AuthorityEvent.RevocationListFailed.TIMEOUT, attempt = 1))
            logs.entries.map { entry -> entry.first } shouldBe
                listOf(LogLevel.Info, LogLevel.Warn, LogLevel.Info, LogLevel.Error)
        }
    }
})
