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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.policyOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.federation.fixture.OWN_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CELL
import com.davils.kortex.controlplane.internal.federation.fixture.PEER_CONTROL_PLANE
import com.davils.kortex.controlplane.internal.federation.fixture.peeringOf
import com.davils.kortex.controlplane.internal.federation.fixture.sliceOf
import com.davils.kortex.controlplane.internal.registry.Listed
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAccessPolicy
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceList
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResponse
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.io.encoding.Base64
import kotlin.time.Duration.Companion.seconds

private const val PAGE: Int = 2

private val names: List<String> = listOf("a", "b", "c", "d", "e")

private fun Parts.replica(): Parts = Parts(
    client = client,
    trustDomain = TrustDomain.of(TRUST_DOMAIN),
    admins = setOf(OPERATOR),
    instanceTtl = 10.seconds,
    locality = locality,
)

private suspend fun Parts.policies(token: String?): Outcome<Listed<ControlPlaneAccessPolicy>, ControlPlaneFailure> =
    withPrincipal(principal(OPERATOR)) { policyDesk.list(limit = PAGE, token = token) }

private suspend fun Parts.pageAfter(page: Listed<ControlPlaneAccessPolicy>): Listed<ControlPlaneAccessPolicy> {
    val listed = policies(page.next)
    return checkNotNull(listed.getOrNull())
}

private suspend fun Parts.exported(token: String?): ControlPlaneEndpointSliceList {
    val listed = withPrincipal(principal(PEER_CONTROL_PLANE)) {
        EndpointsApi { this@exported }.listEndpointSlices(limit = PAGE, `continue` = token, minResourceVersion = null)
    }
    return listed.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>().body
}

class ReplicasTest : FunSpec({
    context("a list whose pages are served by several instances of the control plane") {
        test("is read whole at the revision of its first page") {
            withParts { parts, _ ->
                names.forEach { name -> parts.accessPolicies.put(policyOf(name)) }
                val first = checkNotNull(parts.policies(token = null).getOrNull())
                parts.accessPolicies.put(policyOf("bb"))
                parts.accessPolicies.delete(name = "e", version = null)
                val second = parts.replica().pageAfter(first)
                val third = parts.replica().pageAfter(second)
                val read = listOf(first, second, third)
                read.flatMap { page -> page.items.map { policy -> policy.metadata.name } } shouldBe names
                read.map { page -> page.revision }.distinct() shouldBe listOf(first.revision)
                third.next shouldBe null
            }
        }

        test("starts anew once etcd forgot that revision, and for a revision etcd never had") {
            withParts { parts, broken ->
                names.forEach { name -> parts.accessPolicies.put(policyOf(name)) }
                val first = checkNotNull(parts.policies(token = null).getOrNull())
                parts.accessPolicies.put(policyOf("f"))
                val latest = checkNotNull(parts.accessPolicies.revision().getOrNull())
                broken.kv.compact(latest)
                val expired = Outcome.Failure(ControlPlaneFailure.Expired)
                parts.replica().policies(first.next) shouldBe expired
                listOf(latest * 2L, 0L, -1L).forEach { revision ->
                    val token = Base64.UrlSafe.encode("$revision:a".encodeToByteArray())
                    parts.replica().policies(token) shouldBe expired
                }
                broken.isBroken = true
                parts.replica().policies(first.next) shouldBe Outcome.Failure(ControlPlaneFailure.Unavailable)
            }
        }

        test("is paged for a peer as well, with nothing but what its peering exports") {
            withParts { parts, _ ->
                parts.peerings.put(peeringOf())
                val exported = names.map { name -> sliceOf(name = "orders-$name", cell = OWN_CELL) }
                exported.forEach { slice -> parts.endpointSlices.put(slice) }
                parts.endpointSlices.put(sliceOf(name = "orders-bb"))
                val replicas = names.chunked(PAGE).map { _ -> parts.replica() }
                coroutineScope {
                    val running = replicas.map { replica -> launch { replica.peeringCache.run() } }
                    awaitThat { replicas.all { replica -> PEER_CELL in replica.peeringCache.snapshot.items } }
                    val first = replicas[0].exported(token = null)
                    val second = replicas[1].exported(first.`continue`)
                    val third = replicas[2].exported(second.`continue`)
                    val read = listOf(first, second, third)
                    read.map { page -> page.items.size } shouldBe listOf(2, 2, 1)
                    read.flatMap { page -> page.items.map { slice -> slice.metadata.name } } shouldBe
                        names.map { name -> "orders-$name" }
                    third.`continue` shouldBe null
                    running.forEach { job -> job.cancelAndJoin() }
                }
            }
        }
    }
})
