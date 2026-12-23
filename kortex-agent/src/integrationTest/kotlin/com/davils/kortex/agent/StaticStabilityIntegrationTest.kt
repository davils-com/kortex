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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.agent

import com.davils.kaddon.core.HostBuilder
import com.davils.konnect.core.port.Port
import com.davils.kore.core.failure.attempted
import com.davils.kortex.agent.fixture.Member
import com.davils.kortex.agent.fixture.PAY_PATH
import com.davils.kortex.agent.fixture.Root
import com.davils.kortex.agent.fixture.Rotation
import com.davils.kortex.agent.fixture.paying
import com.davils.kortex.agent.fixture.value
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.server.standard.Health
import com.davils.krypt.asn1.DerInteger
import com.davils.krypt.x509.Certificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 240_000L
private const val ORDERS: String = "orders"
private const val PAYMENTS: String = "payments"
private const val LAST_STEP: Int = 3

private val patience = 60.seconds
private val poll = 100.milliseconds
private val outage = 7.seconds
private val SHORT_VALIDITY = 4.seconds
private val ROTATION_VALIDITY = 10.seconds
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

private fun MeshAgent.serial(): DerInteger = credentials.current.identity.certificate.serialNumber

private suspend fun awaitThat(condition: suspend () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

private fun rotationOf(issuer: Root, anchors: List<Certificate>, step: Int, port: Port): Rotation = Rotation(
    issuer = issuer,
    anchors = anchors,
    sequence = step.toLong(),
    validity = ROTATION_VALIDITY,
    meshPort = port,
)

private fun MeshAgent.isIssuedBy(root: Root): Boolean =
    credentials.current.identity.certificate.issuer == root.certificate.subject

private suspend fun ServiceClients.failuresUntil(isDone: AtomicBoolean): Int {
    var failures = 0
    while (!isDone.load()) {
        if (!isPaying()) failures += 1
        delay(poll)
    }
    return failures
}

private suspend fun ServiceClients.failuresDuring(window: Duration): Int {
    val end = TimeSource.Monotonic.markNow() + window
    var failures = 0
    while (end.hasNotPassedNow()) {
        if (!isPaying()) failures += 1
        delay(poll)
    }
    return failures
}

class StaticStabilityIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a mesh whose control plane and authority stop") {
        test("keeps serving every call for longer than three times the time to live of an instance") {
            val root = Root.create()
            root.withControlPlane(validity = 20.seconds) { node ->
                root.withMember(PAYMENTS, node, payments) { _ ->
                    root.withMember(ORDERS, node) { orders ->
                        val clients = checkNotNull(orders.addon(Clients))
                        node.registry.put(policy).value()
                        awaitThat { clients.isPaying() }
                        node.service.stop()
                        clients.failuresDuring(outage) shouldBe 0
                    }
                }
            }
        }
    }

    context("a mesh whose etcd loses its leader") {
        test("renews the certificates of its services and keeps serving their calls") {
            val root = Root.create()
            root.withControlPlaneOn(validity = 6.seconds) { node, etcd ->
                root.withMember(PAYMENTS, node, payments) { _ ->
                    root.withMember(ORDERS, node) { orders ->
                        val clients = checkNotNull(orders.addon(Clients))
                        val agent = checkNotNull(orders.addon(Agent))
                        node.registry.put(policy).value()
                        awaitThat { clients.isPaying() }
                        etcd.faults.loseLeader()
                        val before = agent.serial()
                        awaitThat { agent.serial() != before }
                        clients.isPaying() shouldBe true
                        etcd.faults.electLeader()
                    }
                }
            }
        }
    }

    context("a control plane that starts again after an outage") {
        test("keeps the endpoints of the services and their calls while the instances register again") {
            val root = Root.create()
            root.withControlPlaneOn(validity = 20.seconds) { node, etcd ->
                root.withMember(PAYMENTS, node, payments) { _ ->
                    root.withMember(ORDERS, node) { orders ->
                        val clients = checkNotNull(orders.addon(Clients))
                        val discovery = checkNotNull(checkNotNull(orders.addon(Agent)).discovery)
                        node.registry.put(policy).value()
                        awaitThat { clients.isPaying() }
                        val port = node.meshPort
                        node.service.stop()
                        delay(outage)
                        root.withRestartedControlPlane(etcd = etcd, validity = 20.seconds, meshPort = port) { _ ->
                            clients.failuresDuring(outage) shouldBe 0
                            discovery.endpoints(PAYMENTS).size shouldBe 1
                        }
                    }
                }
            }
        }
    }

    context("services whose certificates expired while the authority was down") {
        test("enroll again through their recovery once it is back and call each other again") {
            val root = Root.create()
            root.withControlPlaneOn(validity = SHORT_VALIDITY) { first, etcd ->
                val current = AtomicReference(first)
                val recovering: (String) -> Member = { service ->
                    Member(
                        isDiscovering = service == ORDERS,
                        agent = { recovery = { root.enrollment(current.load(), service) } },
                        extra = { if (service == PAYMENTS) paymentAddons() },
                    )
                }
                root.withMember(PAYMENTS, first, recovering(PAYMENTS)) { _ ->
                    root.withMember(ORDERS, first, recovering(ORDERS)) { orders ->
                        val clients = checkNotNull(orders.addon(Clients))
                        val agent = checkNotNull(orders.addon(Agent))
                        first.registry.put(policy).value()
                        awaitThat { clients.isPaying() }
                        val before = agent.serial()
                        val port = first.meshPort
                        first.service.stop()
                        delay(SHORT_VALIDITY + 1.seconds)
                        root.withRestartedControlPlane(
                            etcd = etcd,
                            validity = SHORT_VALIDITY,
                            meshPort = port,
                        ) { node ->
                            current.store(node)
                            awaitThat { agent.serial() != before && clients.isPaying() }
                        }
                    }
                }
            }
        }
    }

    context("the rotation of the authority of a mesh") {
        test("moves every service to a new root without a failed call") {
            val old = Root.create(name = "kortex-old-root")
            val new = Root.create(name = "kortex-new-root")
            old.withControlPlaneOn(validity = ROTATION_VALIDITY) { first, etcd ->
                old.withMember(PAYMENTS, first, payments) { paying ->
                    old.withMember(ORDERS, first) { orders ->
                        val clients = checkNotNull(orders.addon(Clients))
                        val agents = listOf(checkNotNull(orders.addon(Agent)), checkNotNull(paying.addon(Agent)))
                        first.registry.put(policy).value()
                        awaitThat { clients.isPaying() }
                        val port = first.meshPort
                        val done = AtomicBoolean(false)
                        coroutineScope {
                            val failures = async { clients.failuresUntil(done) }
                            first.service.stop()
                            val both = listOf(old.certificate, new.certificate)
                            val step1 = rotationOf(issuer = old, anchors = both, step = 1, port = port)

                            old.withRotatedControlPlane(etcd, step1) { _ ->
                                awaitThat { agents.all { agent -> agent.credentials.sequence == 1L } }
                            }
                            val step2 = rotationOf(issuer = new, anchors = both, step = 2, port = port)

                            old.withRotatedControlPlane(etcd, step2) { _ ->
                                awaitThat { agents.all { agent -> agent.isIssuedBy(new) } }
                            }
                            val only = listOf(new.certificate)
                            val step3 = rotationOf(issuer = new, anchors = only, step = LAST_STEP, port = port)

                            old.withRotatedControlPlane(etcd, step3) { _ ->
                                awaitThat { agents.all { agent -> agent.credentials.sequence == LAST_STEP.toLong() } }
                                done.store(true)
                                failures.await() shouldBe 0
                            }
                        }
                    }
                }
            }
        }
    }
})
