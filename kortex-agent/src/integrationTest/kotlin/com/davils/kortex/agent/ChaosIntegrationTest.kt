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
package com.davils.kortex.agent

import com.davils.kaddon.core.HostBuilder
import com.davils.kore.core.failure.attempted
import com.davils.kortex.agent.fixture.Member
import com.davils.kortex.agent.fixture.PAY_PATH
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.agent.fixture.paying
import com.davils.kortex.agent.fixture.value
import com.davils.kortex.fixture.etcd.MemoryEtcd
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.server.standard.Health
import com.davils.kvant.core.failure.ServerError
import com.davils.kvant.core.failure.StatusCode
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 900_000L
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val PLANNED_FAILURES: Int = 40
private const val HUNG_READS: Int = 4
private const val RANGE: String = "etcdserverpb.KV/Range"
private const val TXN: String = "etcdserverpb.KV/Txn"

private val patience = 60.seconds
private val poll = 100.milliseconds
private val window = 5.seconds
private val validity = 30.seconds
private val lag = 300.milliseconds
private val recovery = 15.seconds
private val policy: ControlPlaneAccessPolicy = ControlPlaneAccessPolicy(
    metadata = ControlPlaneMetadata(name = "orders-to-payments"),
    target = PAYMENTS,
    sources = listOf(ORDERS),
)
private val payments: Member = Member(isDiscovering = false, extra = { paymentAddons() })

private fun HostBuilder.paymentAddons() {
    install(Health)
    install(paying())
}

private suspend fun ServiceClients.isPaying(): Boolean {
    val answer = attempted { http(PAYMENTS).get("https://$PAYMENTS$PAY_PATH") }.getOrNull()
    return answer?.status == HttpStatusCode.OK
}

private suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

private suspend fun ServiceClients.failuresDuring(span: Duration): Int {
    val end = TimeSource.Monotonic.markNow() + span
    var failures = 0
    while (end.hasNotPassedNow()) {
        if (!isPaying()) failures += 1
        delay(poll)
    }
    return failures
}

private suspend fun survives(inject: MemoryEtcd.() -> Unit, heal: MemoryEtcd.() -> Unit = {}) {
    val root = Root.create()
    root.withControlPlaneOn(validity = validity) { node, etcd ->
        root.withMember(PAYMENTS, node, payments) { _ ->
            root.withMember(ORDERS, node) { orders ->
                val clients = checkNotNull(orders.addon(Clients))
                val discovery = checkNotNull(checkNotNull(orders.addon(Agent)).discovery)
                node.registry.put(policy).value()
                awaitThat { clients.isPaying() && discovery.endpoints(PAYMENTS).size == 1 }
                etcd.inject()
                clients.failuresDuring(window) shouldBe 0
                etcd.heal()
                withTimeout(recovery) {
                    root.withMember(PAYMENTS, node, payments) { _ ->
                        awaitThat { discovery.endpoints(PAYMENTS).size == 2 }
                    }
                    awaitThat { discovery.endpoints(PAYMENTS).size == 1 }
                }
                clients.isPaying() shouldBe true
            }
        }
    }
}

class ChaosIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a mesh whose etcd breaks every watch and keepalive stream") {
        test("keeps serving its calls and sees the instances that come and go afterwards") {
            survives(inject = { faults.breakStreams() })
        }
    }

    context("a mesh whose etcd splits its watch responses and replays a revision too early") {
        test("keeps serving its calls and sees every instance exactly once") {
            survives(inject = {
                faults.fragmentWatches(events = 1)
                faults.replayEarlier()
            })
        }
    }

    context("a mesh whose etcd compacts the history its watches resume from") {
        test("syncs again, keeps serving its calls and sees the instances that come and go afterwards") {
            survives(inject = {
                faults.compact(revision)
                faults.breakStreams()
            })
        }
    }

    context("a mesh whose etcd delays every watch message") {
        test("keeps serving its calls and sees the instances that come and go late") {
            survives(inject = { faults.delayWatch(lag) })
        }
    }

    context("a mesh whose etcd loses its leader") {
        test("keeps serving its calls and recovers once a leader is elected") {
            survives(inject = { faults.loseLeader() }, heal = { faults.electLeader() })
        }
    }

    context("a mesh whose connections to etcd fail") {
        test("keeps serving its calls and recovers once etcd answers again") {
            survives(
                inject = { faults.failTransport(code = StatusCode.UNAVAILABLE, times = PLANNED_FAILURES) },
                heal = { faults.clear() },
            )
        }
    }

    context("a mesh whose etcd ran out of space") {
        test("keeps serving its calls while every write is refused and recovers afterwards") {
            survives(
                inject = { faults.fail(error = ServerError.NO_SPACE, times = PLANNED_FAILURES, method = TXN) },
                heal = { faults.clear() },
            )
        }
    }

    context("a mesh whose etcd never answers some reads") {
        test("keeps serving its calls while the reads run into their deadline") {
            survives(inject = { faults.hang(method = RANGE, times = HUNG_READS) }, heal = { faults.clear() })
        }
    }
})
