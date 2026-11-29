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

package com.davils.kortex.store

import com.davils.konnect.core.port.Port
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.server.Server
import com.davils.kortex.store.fixture.LOOPBACK
import com.davils.kortex.store.fixture.decoded
import com.davils.kortex.store.fixture.encoded
import com.davils.kortex.store.fixture.fetched
import com.davils.kortex.store.fixture.ipcAddress
import com.davils.kortex.store.fixture.ipcClientOf
import com.davils.kortex.store.fixture.ipcPrincipal
import com.davils.kortex.store.fixture.meshClientOf
import com.davils.kortex.store.fixture.posted
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.utils.io.readLine
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

private const val OK: Int = 200
private const val BAD_REQUEST: Int = 400
private const val FORBIDDEN: Int = 403
private const val NOT_FOUND: Int = 404
private const val CONFLICT: Int = 409
private const val FULL: Int = 507
private const val PAYMENTS: String = "payments"
private const val QUOTA: Long = 1_048_576L
private const val TTL_SECONDS: Long = 60L
private const val REVISION: String = "revision"
private const val CODE: String = "code"
private const val COUNT: String = "count"
private const val SUCCEEDED: String = "succeeded"
private const val DATA: String = "data:"
private const val BASE: String = "http://store/store"
private const val PUT: String = "$BASE/put"
private const val RANGE: String = "$BASE/range"
private const val TXN: String = "$BASE/txn"
private const val LEASES: String = "$BASE/leases"
private const val SECOND: Long = 2L
private const val THIRD: Long = 3L
private const val ORDERS_PREFIX: String = "/orders/"

private val orders: String = encoded(ORDERS_PREFIX)
private val order: String = encoded("/orders/1")
private val ordersRange: String = """{"range":{"kind":"prefix","key":"$orders"}}"""

private fun putOf(key: String, value: String): String = """{"key":"$key","value":"${encoded(value)}"}"""

private suspend fun <R> withIpcStore(block: suspend (HttpClient) -> R): R {
    val address = ipcAddress()
    return withTestService(configure = {
        install(Server) { ipc { this.address = address } }
        install(Store) {
            quotaBytes = QUOTA
            access {
                allow(ipcPrincipal) {
                    read(KeyRange.Prefix(Key.of(ORDERS_PREFIX)))
                    write(KeyRange.Prefix(Key.of(ORDERS_PREFIX)))
                }
            }
        }
    }) { _ -> ipcClientOf(address).use { client -> block(client) } }
}

private suspend fun watchedEvents(client: HttpClient, url: String, count: Int): List<String> {
    val lines = mutableListOf<String>()
    client.prepareGet(url).execute { response ->
        val channel = response.bodyAsChannel()
        while (lines.size < count) {
            val line = channel.readLine() ?: break
            if (line.startsWith(DATA)) lines += line.removePrefix(DATA).trim()
        }
    }
    return lines
}

class StoreIntegrationTest : FunSpec({
    context("the API over IPC") {
        test("writes, reads and deletes the keys the peer may use") {
            withIpcStore { client ->
                val put = posted(client = client, url = PUT, body = putOf(key = order, value = "1"))
                put.status shouldBe OK
                put.number(REVISION) shouldBe SECOND
                val range = posted(client = client, url = RANGE, body = ordersRange)
                range.status shouldBe OK
                val value = range.list("values").single().jsonObject
                decoded(checkNotNull(value["value"]).jsonPrimitive.content) shouldBe "1"
                range.number(COUNT) shouldBe 1L
                val deletion = """{"range":{"kind":"prefix","key":"$orders"},"previous":true}"""
                posted(client = client, url = "$BASE/delete", body = deletion).number("deleted") shouldBe 1L
                fetched(client = client, url = "$BASE/status").number(REVISION) shouldBe THIRD
            }
        }

        test("runs a transaction that compares and writes at once") {
            withIpcStore { client ->
                val compare = """{"key":"$order","target":"version","comparison":"equal","number":0}"""
                val body = """{"compares":[$compare],"success":[{"put":${putOf(key = order, value = "first")}}]}"""
                val done = posted(client = client, url = TXN, body = body)
                done.status shouldBe OK
                done.text(SUCCEEDED) shouldBe "true"
                posted(client = client, url = TXN, body = body).text(SUCCEEDED) shouldBe "false"
                val first = putOf(key = order, value = "a")
                val second = putOf(key = order, value = "b")
                val twice = """{"compares":[],"success":[{"put":$first},{"put":$second}]}"""
                val refused = posted(client = client, url = TXN, body = twice)
                refused.status shouldBe BAD_REQUEST
                refused.text(CODE) shouldBe "duplicateKey"
            }
        }

        test("refuses what the peer may not do and what breaks a rule") {
            withIpcStore { client ->
                val foreign = posted(client = client, url = PUT, body = putOf(key = encoded("/bills/1"), value = "1"))
                foreign.status shouldBe FORBIDDEN
                foreign.text(CODE) shouldBe "permissionDenied"
                posted(client = client, url = "$BASE/compact", body = """{"revision":1}""").status shouldBe FORBIDDEN
                val between = """{"range":{"kind":"between","key":"$order"}}"""
                posted(client = client, url = RANGE, body = between).status shouldBe BAD_REQUEST
                val later = """{"range":{"kind":"prefix","key":"$orders"},"revision":$THIRD}"""
                val future = posted(client = client, url = RANGE, body = later)
                future.status shouldBe CONFLICT
                future.text(CODE) shouldBe "futureRevision"
                val large = "x".repeat(QUOTA.toInt() / 2)
                val half = posted(client = client, url = PUT, body = putOf(key = encoded("/orders/a"), value = large))
                half.status shouldBe OK
                val full = posted(client = client, url = PUT, body = putOf(key = encoded("/orders/b"), value = large))
                full.status shouldBe FULL
                full.text(CODE) shouldBe "quotaExceeded"
            }
        }

        test("grants leases of the peer and ends their keys") {
            withIpcStore { client ->
                val lease = posted(client = client, url = LEASES, body = """{"ttlSeconds":$TTL_SECONDS}""")
                lease.status shouldBe OK
                val id = lease.number("id")
                val bound = """{"key":"$order","value":"${encoded("1")}","lease":$id}"""
                posted(client = client, url = PUT, body = bound).status shouldBe OK
                val leaseUrl = "$LEASES/$id"
                posted(client = client, url = "$leaseUrl/keepalive", body = "").number("keys") shouldBe 1L
                fetched(client = client, url = leaseUrl).number("ttlSeconds") shouldBe TTL_SECONDS
                client.delete(leaseUrl).status.value shouldBe OK
                fetched(client = client, url = leaseUrl).status shouldBe NOT_FOUND
                posted(client = client, url = RANGE, body = ordersRange).number(COUNT) shouldBe 0L
            }
        }

        test("streams the changes of a range as server-sent events") {
            withIpcStore { client ->
                posted(client = client, url = PUT, body = putOf(key = order, value = "1")).status shouldBe OK
                coroutineScope {
                    val url = "$BASE/watch?kind=prefix&key=$orders&startRevision=$SECOND"
                    val events = async { watchedEvents(client = client, url = url, count = 2) }
                    posted(client = client, url = PUT, body = putOf(key = order, value = "2")).status shouldBe OK
                    val seen = events.await()
                    seen.first() shouldContain """"type":"put""""
                    seen.last() shouldContain """"revision":$THIRD"""
                }
                val denied = watchedEvents(client = client, url = "$BASE/watch?kind=all", count = 1)
                denied.single() shouldContain "permissionDenied"
            }
        }
    }

    context("the API on the mesh") {
        test("lets a service of the trust domain use only what its grants permit") {
            val pki = TestPki.create()
            val tls = pki.meshServer(PAYMENTS)
            withTestService(name = PAYMENTS, configure = {
                install(Server) {
                    mesh {
                        host = LOOPBACK
                        port = Port(0)
                        this.tls = tls
                    }
                }
                install(Store) {
                    access {
                        allow(pki.idOf("orders").text) {
                            read(KeyRange.All)
                            write(KeyRange.All)
                        }
                    }
                }
            }) { tested ->
                val port = checkNotNull(checkNotNull(tested.plugin(Server)).meshPort)
                val url = "https://$LOOPBACK:$port/store/put"
                meshClientOf(pki.meshClient(service = "orders", peer = PAYMENTS)).use { client ->
                    posted(client = client, url = url, body = putOf(key = order, value = "1")).status shouldBe OK
                }
                meshClientOf(pki.meshClient(service = "billing", peer = PAYMENTS)).use { client ->
                    posted(client = client, url = url, body = putOf(key = order, value = "2")).status shouldBe FORBIDDEN
                }
            }
        }
    }
})
