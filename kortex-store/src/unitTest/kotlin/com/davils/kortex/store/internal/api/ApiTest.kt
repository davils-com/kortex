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

package com.davils.kortex.store.internal.api

import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.api.model.StoreCompactRequest
import com.davils.kortex.store.api.model.StoreDeleteRequest
import com.davils.kortex.store.api.model.StoreLeaseRequest
import com.davils.kortex.store.api.model.StoreOperation
import com.davils.kortex.store.api.model.StorePutRequest
import com.davils.kortex.store.api.model.StoreRangeKind
import com.davils.kortex.store.api.model.StoreRangeRequest
import com.davils.kortex.store.api.model.StoreTxnRequest
import com.davils.kortex.store.api.model.StoreWatchEventType
import com.davils.kortex.store.api.operation.StoreCompactResponse
import com.davils.kortex.store.api.operation.StoreDeleteResponse
import com.davils.kortex.store.api.operation.StoreGrantLeaseResponse
import com.davils.kortex.store.api.operation.StoreKeepAliveLeaseResponse
import com.davils.kortex.store.api.operation.StoreLeaseResponse
import com.davils.kortex.store.api.operation.StorePutResponse
import com.davils.kortex.store.api.operation.StoreRangeResponse
import com.davils.kortex.store.api.operation.StoreRevokeLeaseResponse
import com.davils.kortex.store.api.operation.StoreStatusResponse
import com.davils.kortex.store.api.operation.StoreTxnResponse
import com.davils.kortex.store.api.operation.StoreWatchResponse
import com.davils.kortex.store.fixture.storeOf
import com.davils.kortex.store.internal.api.fixture.Failing
import com.davils.kortex.store.internal.api.fixture.PRINCIPAL
import com.davils.kortex.store.internal.api.fixture.encoded
import com.davils.kortex.store.internal.api.fixture.failures
import com.davils.kortex.store.internal.api.fixture.wireRangeOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.single
import kotlinx.coroutines.flow.toList

private const val LEASE: Long = 7L
private const val SECOND: Long = 2L
private const val TXN_ANSWER: Int = 3
private const val COMPACT_ANSWER: Int = 4

private val compacted = failures[0]
private val duplicate = failures[2]
private val missing = failures[3]
private val full = failures[6]
private val denied = failures[7]
private val closed = failures[10]
private const val TTL: Int = 10

private val all: StoreRangeRequest = StoreRangeRequest(range = wireRangeOf(StoreRangeKind.ALL))
private val put: StorePutRequest = StorePutRequest(key = encoded("a"), value = encoded("1"))
private val delete: StoreDeleteRequest = StoreDeleteRequest(range = wireRangeOf(StoreRangeKind.ALL))
private val txn: StoreTxnRequest = StoreTxnRequest(compares = emptyList(), success = emptyList())

private suspend fun answersOf(client: StoreClient): List<Any> {
    val callers = Callers { _ -> client }
    val kv = KvApi(callers)
    val leases = LeasesApi(callers)
    return withPrincipal(principal(PRINCIPAL)) {
        listOf(
            kv.range(all),
            kv.put(put),
            kv.delete(delete),
            kv.txn(txn),
            kv.compact(StoreCompactRequest(revision = 1L)),
            leases.grantLease(StoreLeaseRequest(ttlSeconds = TTL)),
            leases.keepAliveLease(LEASE),
            leases.lease(LEASE),
            leases.revokeLease(LEASE),
            StatusApi(callers).status(),
        )
    }
}

class ApiTest : FunSpec({
    context("a refusal of the store") {
        test("answers every operation with the status of its kind and names its code") {
            failures.forEach { failure ->
                val code = errorOf(failure).code.value
                answersOf(Failing(failure)).forEach { answer ->
                    answer.toString() shouldNotStartWith "Ok"
                    answer.toString() shouldContain code
                }
            }
        }

        test("maps each kind of failure to its status") {
            refusalOf(compacted) shouldBe Refusal.Conflict
            refusalOf(duplicate) shouldBe Refusal.Invalid
            refusalOf(missing) shouldBe Refusal.Missing
            refusalOf(full) shouldBe Refusal.Full
            refusalOf(denied) shouldBe Refusal.Denied
            refusalOf(closed) shouldBe Refusal.Unavailable
            val answers = answersOf(Failing(full))
            answers[1].shouldBeInstanceOf<StorePutResponse.Status507>()
            answers[TXN_ANSWER].shouldBeInstanceOf<StoreTxnResponse.Status507>()
            val conflicts = answersOf(Failing(compacted))
            conflicts.first().shouldBeInstanceOf<StoreRangeResponse.Conflict>()
            conflicts[COMPACT_ANSWER].shouldBeInstanceOf<StoreCompactResponse.Conflict>()
        }
    }

    context("a call without a principal") {
        test("is denied, and a watch ends at once") {
            val callers = Callers { _ -> Failing(compacted) }
            val kv = KvApi(callers)
            val leases = LeasesApi(callers)
            kv.range(all).shouldBeInstanceOf<StoreRangeResponse.Forbidden>()
            kv.put(put).shouldBeInstanceOf<StorePutResponse.Forbidden>()
            kv.delete(delete).shouldBeInstanceOf<StoreDeleteResponse.Forbidden>()
            kv.txn(txn).shouldBeInstanceOf<StoreTxnResponse.Forbidden>()
            leases.grantLease(StoreLeaseRequest(TTL)).shouldBeInstanceOf<StoreGrantLeaseResponse.Forbidden>()
            leases.lease(LEASE).shouldBeInstanceOf<StoreLeaseResponse.NotFound>()
            leases.keepAliveLease(LEASE).shouldBeInstanceOf<StoreKeepAliveLeaseResponse.NotFound>()
            leases.revokeLease(LEASE).shouldBeInstanceOf<StoreRevokeLeaseResponse.NotFound>()
            val status = StatusApi(callers)
            status.status().shouldBeInstanceOf<StoreStatusResponse.Forbidden>()
            val watched = WatchApi(callers).watch(
                kind = StoreRangeKind.ALL,
                key = null,
                end = null,
                startRevision = null,
                previous = null,
            )
            val events = watched.shouldBeInstanceOf<StoreWatchResponse.Ok>().items
            events.single().type shouldBe StoreWatchEventType.CANCELLED
        }
    }

    context("a malformed request") {
        test("is refused before the store is asked") {
            val callers = Callers { _ -> Failing(compacted) }
            val kv = KvApi(callers)
            val broken = StoreRangeRequest(range = wireRangeOf(StoreRangeKind.SINGLE))
            kv.range(broken).shouldBeInstanceOf<StoreRangeResponse.BadRequest>()
            kv.put(StorePutRequest(key = "%", value = "")).shouldBeInstanceOf<StorePutResponse.BadRequest>()
            val deletion = StoreDeleteRequest(range = wireRangeOf(StoreRangeKind.ALL, key = "a"))
            kv.delete(deletion).shouldBeInstanceOf<StoreDeleteResponse.BadRequest>()
            val transaction = StoreTxnRequest(compares = emptyList(), success = listOf(StoreOperation()))
            kv.txn(transaction).shouldBeInstanceOf<StoreTxnResponse.BadRequest>()
            val watched = WatchApi(callers).watch(
                kind = StoreRangeKind.SINGLE,
                key = null,
                end = null,
                startRevision = null,
                previous = null,
            )
            watched.shouldBeInstanceOf<StoreWatchResponse.BadRequest>()
        }
    }

    context("an answer of the store") {
        test("carries what the store did") {
            val store = storeOf()
            val callers = Callers { _ -> store }
            val kv = KvApi(callers)
            val leases = LeasesApi(callers)
            withPrincipal(principal(PRINCIPAL)) {
                val written = kv.put(put).shouldBeInstanceOf<StorePutResponse.Ok>()
                written.body.revision shouldBe SECOND
                val found = kv.range(all).shouldBeInstanceOf<StoreRangeResponse.Ok>()
                found.body.count shouldBe 1L
                val done = kv.txn(txn).shouldBeInstanceOf<StoreTxnResponse.Ok>()
                done.body.succeeded shouldBe true
                kv.compact(StoreCompactRequest(revision = SECOND)).shouldBeInstanceOf<StoreCompactResponse.Ok>()
                val granted = leases.grantLease(StoreLeaseRequest(TTL)).shouldBeInstanceOf<StoreGrantLeaseResponse.Ok>()
                val id = granted.body.id
                val kept = leases.keepAliveLease(id).shouldBeInstanceOf<StoreKeepAliveLeaseResponse.Ok>()
                kept.body.ttlSeconds shouldBe TTL
                leases.lease(id).shouldBeInstanceOf<StoreLeaseResponse.Ok>()
                leases.revokeLease(id).shouldBeInstanceOf<StoreRevokeLeaseResponse.Ok>()
                val answered = StatusApi(callers)
                val status = answered.status().shouldBeInstanceOf<StoreStatusResponse.Ok>()
                status.body.revision shouldBe SECOND
                val deleted = kv.delete(delete).shouldBeInstanceOf<StoreDeleteResponse.Ok>()
                deleted.body.deleted shouldBe 1L
                val watched = WatchApi(callers).watch(
                    kind = StoreRangeKind.ALL,
                    key = null,
                    end = null,
                    startRevision = SECOND,
                    previous = true,
                )
                val events = watched.shouldBeInstanceOf<StoreWatchResponse.Ok>().items
                store.close()
                events.toList().last().type shouldBe StoreWatchEventType.CANCELLED
            }
        }
    }
})
