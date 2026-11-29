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

package com.davils.kortex.store.internal

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.principal.principal
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.KeyValueStore
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import com.davils.kortex.store.WatchEvent
import com.davils.kortex.store.fixture.bytesOf
import com.davils.kortex.store.fixture.configurationOf
import com.davils.kortex.store.fixture.counting
import com.davils.kortex.store.fixture.keyOf
import com.davils.kortex.store.fixture.value
import com.davils.kortex.store.put
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val ORDERS: String = "spiffe://kortex.test/service/orders"
private const val BILLING: String = "spiffe://kortex.test/service/billing"
private const val ADMIN: String = "store-admin"

private val ordersRange: KeyRange = KeyRange.Prefix(keyOf("/orders/"))
private val order = keyOf("/orders/1")
private val bill = keyOf("/bills/1")
private val ttl: Duration = 10.seconds
private val third: Revision = Revision(3L)

private fun storeOf(): KeyValueStore {
    val configuration = configurationOf {
        access {
            allow(ORDERS) {
                read(ordersRange)
                write(ordersRange)
            }
            allow(BILLING) { read(ordersRange) }
            allowRole(ADMIN) { isCompactAllowed = true }
        }
    }
    val local = LocalStore(configuration = configuration, timeSource = TestTimeSource(), entropy = counting())
    return KeyValueStore(configuration = configuration, local = local)
}

class GuardedTest : FunSpec({
    context("a client for a principal") {
        test("may read and write only what its grants permit") {
            val store = storeOf()
            val orders = store.clientFor(principal(ORDERS))
            val billing = store.clientFor(principal(BILLING))
            orders.put(order, bytesOf("1")).value()
            billing.range(Operation.Range(KeyRange.Single(order))).value().count shouldBe 1L
            billing.put(order, bytesOf("2")).failureOrNull() shouldBe StoreFailure.PermissionDenied
            orders.put(bill, bytesOf("1")).failureOrNull() shouldBe StoreFailure.PermissionDenied
            orders.range(Operation.Range(KeyRange.All)).failureOrNull() shouldBe StoreFailure.PermissionDenied
            orders.delete(Operation.Delete(ordersRange)).value().deleted shouldBe 1L
            billing.delete(Operation.Delete(ordersRange)).failureOrNull() shouldBe StoreFailure.PermissionDenied
            orders.status().value().revision shouldBe third
            orders.toString() shouldContain "1 grants"
        }

        test("may run a transaction only when it may read every comparison and run every operation") {
            val store = storeOf()
            val orders = store.clientFor(principal(ORDERS))
            val readable = listOf(Compare.Version(order, Comparison.Equal, 0L))
            val putting = Txn(compares = readable, success = listOf(Operation.Put(order, bytesOf("1"))))
            orders.txn(putting).value().isSucceeded shouldBe true
            val foreign = listOf(Compare.Version(bill, Comparison.Equal, 0L))
            val comparing = Txn(compares = foreign, success = emptyList())
            orders.txn(comparing).failureOrNull() shouldBe StoreFailure.PermissionDenied
            val writing = Txn(
                compares = readable,
                success = emptyList(),
                failure = listOf(Operation.Put(bill, bytesOf("1"))),
            )
            orders.txn(writing).failureOrNull() shouldBe StoreFailure.PermissionDenied
            val ranging = Txn(emptyList(), listOf(Operation.Range(KeyRange.All)))
            orders.txn(ranging).failureOrNull() shouldBe StoreFailure.PermissionDenied
            val own = Txn(emptyList(), listOf(Operation.Range(ordersRange), Operation.Delete(ordersRange)))
            val done = orders.txn(own).value()
            done.results.size shouldBe 2
        }

        test("may watch only what it may read and compact only by its role") {
            val store = storeOf()
            val billing = store.clientFor(principal(BILLING))
            billing.watch(KeyRange.All).toList() shouldBe listOf(WatchEvent.Cancelled(StoreFailure.PermissionDenied))
            store.client.put(order, bytesOf("1")).value()
            val watched = billing.watch(ordersRange, Revision.FIRST)
            val seen = watched.take(1).toList()
            seen.single().shouldBeInstanceOf<WatchEvent.Put>()
            billing.compact(Revision.FIRST).failureOrNull() shouldBe StoreFailure.PermissionDenied
            val admin = store.clientFor(principal("spiffe://kortex.test/user/ops", ADMIN))
            admin.compact(Revision.FIRST).value() shouldBe Revision.FIRST
            store.client
                .status()
                .value()
                .watchers shouldBe 0
        }

        test("may hold only leases of its own") {
            val store = storeOf()
            val orders = store.clientFor(principal(ORDERS))
            val billing = store.clientFor(principal(BILLING))
            billing.grant(ttl).failureOrNull() shouldBe StoreFailure.PermissionDenied
            val lease = orders.grant(ttl).value()
            orders.put(Operation.Put(order, bytesOf("1"), lease.id)).value()
            orders.keepAlive(lease.id).value().keys shouldBe 1
            orders.lease(lease.id).value().id shouldBe lease.id
            billing.lease(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
            val foreign = store.client.grant(ttl).value()
            orders.put(Operation.Put(order, bytesOf("2"), foreign.id)).failureOrNull() shouldBe
                StoreFailure.PermissionDenied
            orders.revoke(lease.id).value() shouldBe third
            orders.keepAlive(lease.id).failureOrNull() shouldBe StoreFailure.LeaseNotFound(lease.id)
        }

        test("of a principal without grants may do nothing") {
            val store = storeOf()
            val stranger = store.clientFor(principal("spiffe://kortex.test/service/stranger"))
            stranger.status().failureOrNull() shouldBe StoreFailure.PermissionDenied
            store.toString() shouldContain "3 grants"
        }
    }
})
