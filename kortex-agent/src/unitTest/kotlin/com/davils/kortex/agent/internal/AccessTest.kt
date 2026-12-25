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

package com.davils.kortex.agent.internal

import com.davils.kore.core.principal.principal
import com.davils.kortex.agent.fixture.policyOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneTrustBundle
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

private const val DOMAIN: String = "kortex.test"
private const val PAYMENTS: String = "payments"
private const val ORDERS: String = "orders"
private const val AUDIT: String = "audit"
private const val SHIPPING: String = "shipping"
private const val SERVICE: String = "service"
private const val LIST: String = "listPayments"
private const val REFUND: String = "refund"
private const val PEER_CELL: String = "cell-b"
private const val PEER_DOMAIN: String = "cell-b.test"
private const val FAR_DOMAIN: String = "cell-c.test"
private const val FAR_CELL: String = "cell-c"
private const val REGION: String = "eu"
private const val COLLISION_MILLIS: Long = 300L

private fun idOf(service: String, domain: String = DOMAIN): String = "spiffe://$domain/service/$service"

class AccessTest : FunSpec({
    context("the access to a service") {
        test("is granted to its own instances and the sources of its policies, with operations or without") {
            val access = Access(service = PAYMENTS, trustDomain = TrustDomain.of(DOMAIN))
            access.allows(principal(idOf(PAYMENTS))) shouldBe true
            access.allows(principal(idOf(ORDERS))) shouldBe false
            val policies = listOf(
                policyOf(target = PAYMENTS, source = ORDERS),
                policyOf(target = "billing", source = SHIPPING),
                policyOf(target = PAYMENTS, source = AUDIT, operations = listOf("refund")),
                policyOf(target = PAYMENTS, source = "ledger", operations = emptyList()),
            )
            access.update(policies.associateBy { policy -> policy.metadata.name })
            access.allows(principal(idOf(ORDERS))) shouldBe true
            access.allows(principal(idOf("ledger"))) shouldBe true
            access.allows(principal(idOf(SHIPPING))) shouldBe false
            access.allows(principal(idOf(AUDIT))) shouldBe true
            access.allows(principal(idOf(ORDERS, domain = "other.test"))) shouldBe false
            access.allows(principal("spiffe://$DOMAIN/node/orders")) shouldBe false
            access.allows(principal("spiffe://$DOMAIN/service/orders/extra")) shouldBe false
            access.allows(principal("ipc:orders")) shouldBe false
        }

        test("names the service of an identity only within its own trust domain") {
            val domain = TrustDomain.of(DOMAIN)
            serviceOf(domain.idOf(SERVICE, ORDERS), domain) shouldBe ORDERS
            serviceOf(domain.idOf("node", ORDERS), domain) shouldBe null
            serviceOf(domain.idOf(SERVICE), domain) shouldBe null
            serviceOf(TrustDomain.of(PEER_DOMAIN).idOf(SERVICE, ORDERS), domain) shouldBe null
        }

        test("stays withdrawn when a policy goes while the federated cells change") {
            val access = Access(service = PAYMENTS, trustDomain = TrustDomain.of(DOMAIN))
            val policy = policyOf(target = PAYMENTS, source = ORDERS)
            val withdrawal = thread(start = false) { access.update(emptyMap()) }
            val held = mapOf(policy.metadata.name to policy)
            val reads = AtomicInteger()
            val watched = object : Map<String, ControlPlaneAccessPolicy> by held {
                override val values: Collection<ControlPlaneAccessPolicy>
                    get() {
                        val isColliding = reads.incrementAndGet() == 2
                        if (isColliding) withdrawal.start()
                        if (isColliding) withdrawal.join(COLLISION_MILLIS)
                        return held.values
                    }
            }
            access.update(watched)
            access.allows(principal(idOf(ORDERS))) shouldBe true
            access.federate(emptyMap())
            withdrawal.join()
            access.allows(principal(idOf(ORDERS))) shouldBe false
        }

        test("lets the source of a policy with operations call exactly those operations") {
            val access = Access(service = PAYMENTS, trustDomain = TrustDomain.of(DOMAIN))
            val policies = listOf(
                policyOf(target = PAYMENTS, source = ORDERS),
                policyOf(target = PAYMENTS, source = AUDIT, operations = listOf(REFUND)),
                policyOf(name = "audit-reads", target = PAYMENTS, source = AUDIT, operations = listOf(LIST)),
            )
            access.update(policies.associateBy { policy -> policy.metadata.name })
            access.allows(REFUND, principal(idOf(AUDIT))) shouldBe true
            access.allows(LIST, principal(idOf(AUDIT))) shouldBe true
            access.allows("pay", principal(idOf(AUDIT))) shouldBe false
            access.allows("pay", principal(idOf(ORDERS))) shouldBe true
            access.allows("pay", principal(idOf(PAYMENTS))) shouldBe true
            access.allows(REFUND, principal(idOf(SHIPPING))) shouldBe false
            access.allows(REFUND, null) shouldBe false
        }

        test("keeps a route without a name from the source of a policy with operations") {
            val access = Access(service = PAYMENTS, trustDomain = TrustDomain.of(DOMAIN))
            val policies = listOf(
                policyOf(target = PAYMENTS, source = ORDERS),
                policyOf(target = PAYMENTS, source = AUDIT, operations = listOf(LIST)),
            )
            access.update(policies.associateBy { policy -> policy.metadata.name })
            access.allows(null, principal(idOf(AUDIT))) shouldBe false
            access.allows(null, principal(idOf(ORDERS))) shouldBe true
            access.allows(null, principal(idOf(PAYMENTS))) shouldBe true
            access.allows(null, null) shouldBe false
        }

        test("reaches the instances of another cell only when a policy names that cell and the cell is federated") {
            val access = Access(service = PAYMENTS, trustDomain = TrustDomain.of(DOMAIN))
            val wide = policyOf(target = PAYMENTS, source = ORDERS).copy(cells = listOf(PEER_CELL))
            val narrow = policyOf(name = "audit-reads", target = PAYMENTS, source = AUDIT, operations = listOf(LIST))
            access.update(
                listOf(wide, narrow.copy(cells = listOf(PEER_CELL))).associateBy { policy -> policy.metadata.name },
            )
            val peerOrders = principal(idOf(ORDERS, domain = PEER_DOMAIN))
            access.allows(peerOrders) shouldBe false
            val domains = mapOf(
                TrustDomain.of(PEER_DOMAIN) to PEER_CELL,
                TrustDomain.of(FAR_DOMAIN) to "cell-c",
                TrustDomain.of(DOMAIN) to "own",
            )
            access.federate(domains)
            access.allows(peerOrders) shouldBe true
            access.allows(principal(idOf(ORDERS))) shouldBe true
            access.allows(LIST, principal(idOf(AUDIT, domain = PEER_DOMAIN))) shouldBe true
            access.allows(REFUND, principal(idOf(AUDIT, domain = PEER_DOMAIN))) shouldBe false
            access.allows(principal(idOf(ORDERS, domain = FAR_DOMAIN))) shouldBe false
            access.allows(principal(idOf(PAYMENTS, domain = PEER_DOMAIN))) shouldBe false
            access.allows(principal("spiffe://$PEER_DOMAIN/node/orders")) shouldBe false
            access.allows(LIST, principal("ipc:orders")) shouldBe false
            access.allows(LIST, principal(idOf(SHIPPING, domain = PEER_DOMAIN))) shouldBe false
        }

        test("reaches every federated cell of a region a policy names, also one whose bundle arrives later") {
            val access = Access(service = PAYMENTS, trustDomain = TrustDomain.of(DOMAIN))
            val regional = policyOf(target = PAYMENTS, source = ORDERS).copy(regions = listOf(REGION))
            access.update(mapOf(regional.metadata.name to regional))
            val peerOrders = principal(idOf(ORDERS, domain = PEER_DOMAIN))
            val farOrders = principal(idOf(ORDERS, domain = FAR_DOMAIN))
            access.federate(domains = mapOf(TrustDomain.of(PEER_DOMAIN) to PEER_CELL))
            access.allows(peerOrders) shouldBe false
            val domains = mapOf(TrustDomain.of(PEER_DOMAIN) to PEER_CELL, TrustDomain.of(FAR_DOMAIN) to FAR_CELL)
            access.federate(domains = domains, regions = mapOf(REGION to setOf(PEER_CELL), "us" to setOf(FAR_CELL)))
            access.allows(peerOrders) shouldBe true
            access.allows(farOrders) shouldBe false
            val bundles = listOf(
                ControlPlaneTrustBundle(
                    metadata = ControlPlaneMetadata(name = PEER_CELL),
                    cell = PEER_CELL,
                    region = REGION,
                    trustDomain = PEER_DOMAIN,
                    certificates = listOf("pem"),
                    sequence = 1L,
                ),
            )
            regionsOf(bundles) shouldBe mapOf(REGION to setOf(PEER_CELL))
        }
    }
})
