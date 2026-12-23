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

import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS_ID
import com.davils.kortex.controlplane.fixture.withEtcdParts
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.network.api.controlplane.model.ControlPlaneClaimRequest
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLeaseRequest
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRecordWrite
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneAcquireLeaseResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneClaimResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRecordResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRecordResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRecordResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneReleaseLeaseResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

private const val SPEC_TIMEOUT: Long = 60_000L
private const val LEASE: String = "kron.default"
private const val KEY: String = "1700000000000"
private const val TTL: Int = 10
private const val RETENTION: Int = 60

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

private suspend fun <R> asPayments(block: suspend () -> R): R = withPrincipal(principal(PAYMENTS_ID)) { block() }

class CoordinationApiTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the coordination over the mesh") {
        test("lets a service take, renew and release its own leases, claim once and keep records fenced") {
            withParts { parts, broken ->
                val api = CoordinationApi { parts }
                val request = ControlPlaneLeaseRequest(holder = "a", ttlSeconds = TTL)
                val agentId = principal("spiffe://kortex.test/agent/a")
                withPrincipal(agentId) { api.acquireLease(lease = LEASE, body = request) }
                    .shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.Forbidden>()
                val taken = asOrders { api.acquireLease(lease = LEASE, body = request) }
                    .shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.Ok>()
                    .body
                taken.holder shouldBe "a"
                asOrders {
                    api.acquireLease(
                        lease = LEASE,
                        body = request,
                    )
                }.shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.Ok>()
                asOrders {
                    api.acquireLease(
                        lease = LEASE,
                        body = ControlPlaneLeaseRequest(holder = "b", ttlSeconds = TTL),
                    )
                }.shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.Conflict>()
                asPayments {
                    api.acquireLease(
                        lease = LEASE,
                        body = ControlPlaneLeaseRequest(holder = "b", ttlSeconds = TTL),
                    )
                }.shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.Ok>()
                asOrders {
                    api.acquireLease(
                        lease = "Bad",
                        body = request,
                    )
                }.shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.BadRequest>()
                val unknown1 = api.acquireLease(lease = LEASE, body = request)
                unknown1.shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.Forbidden>()
                val fence = taken.fence
                val claim = ControlPlaneClaimRequest(fence = fence, retentionSeconds = RETENTION)
                asOrders {
                    api.claim(
                        lease = LEASE,
                        key = KEY,
                        body = claim,
                    )
                }.shouldBeInstanceOf<ControlPlaneClaimResponse.Created>()
                asOrders {
                    api.claim(
                        lease = LEASE,
                        key = KEY,
                        body = claim,
                    )
                }.shouldBeInstanceOf<ControlPlaneClaimResponse.Conflict>()
                asOrders { api.claim(lease = LEASE, key = KEY, body = claim.copy(fence = fence + 1L)) }
                    .shouldBeInstanceOf<ControlPlaneClaimResponse.PreconditionFailed>()
                asOrders {
                    api.claim(
                        lease = LEASE,
                        key = "Bad",
                        body = claim,
                    )
                }.shouldBeInstanceOf<ControlPlaneClaimResponse.BadRequest>()
                val unknown2 = api.claim(lease = LEASE, key = KEY, body = claim)
                unknown2.shouldBeInstanceOf<ControlPlaneClaimResponse.Forbidden>()
                asOrders {
                    api.getRecord(
                        lease = LEASE,
                        key = "job",
                    )
                }.shouldBeInstanceOf<ControlPlaneGetRecordResponse.NotFound>()
                asOrders {
                    api.putRecord(
                        lease = LEASE,
                        key = "job",
                        body = ControlPlaneRecordWrite(fence = fence, value = "v"),
                    )
                }.shouldBeInstanceOf<ControlPlanePutRecordResponse.NoContent>()
                asOrders {
                    api.getRecord(
                        lease = LEASE,
                        key = "job",
                    )
                }.shouldBeInstanceOf<ControlPlaneGetRecordResponse.Ok>().body.value shouldBe "v"
                asPayments {
                    api.getRecord(
                        lease = LEASE,
                        key = "job",
                    )
                }.shouldBeInstanceOf<ControlPlaneGetRecordResponse.NotFound>()
                asOrders {
                    api.putRecord(
                        lease = LEASE,
                        key = "job",
                        body = ControlPlaneRecordWrite(fence = fence + 1L, value = "v"),
                    )
                }.shouldBeInstanceOf<ControlPlanePutRecordResponse.PreconditionFailed>()
                asOrders {
                    api.putRecord(
                        lease = LEASE,
                        key = "Bad",
                        body = ControlPlaneRecordWrite(fence = fence, value = "v"),
                    )
                }.shouldBeInstanceOf<ControlPlanePutRecordResponse.BadRequest>()
                api
                    .putRecord(lease = LEASE, key = "job", body = ControlPlaneRecordWrite(fence = fence, value = "v"))
                    .shouldBeInstanceOf<ControlPlanePutRecordResponse.Forbidden>()
                api.getRecord(lease = LEASE, key = "job").shouldBeInstanceOf<ControlPlaneGetRecordResponse.Forbidden>()
                asOrders {
                    api.getRecord(
                        lease = LEASE,
                        key = "Bad",
                    )
                }.shouldBeInstanceOf<ControlPlaneGetRecordResponse.Forbidden>()
                asOrders { api.deleteRecord(lease = LEASE, key = "job", fence = fence + 1L) }
                    .shouldBeInstanceOf<ControlPlaneDeleteRecordResponse.PreconditionFailed>()
                asOrders {
                    api.deleteRecord(
                        lease = LEASE,
                        key = "Bad",
                        fence = fence,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteRecordResponse.Forbidden>()
                val unknown3 = api.deleteRecord(lease = LEASE, key = "job", fence = fence)
                unknown3.shouldBeInstanceOf<ControlPlaneDeleteRecordResponse.Forbidden>()
                asOrders {
                    api.deleteRecord(
                        lease = LEASE,
                        key = "job",
                        fence = fence,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteRecordResponse.NoContent>()
                asOrders { api.releaseLease(lease = LEASE, fence = fence + 1L) }
                    .shouldBeInstanceOf<ControlPlaneReleaseLeaseResponse.PreconditionFailed>()
                asOrders {
                    api.releaseLease(
                        lease = "Bad",
                        fence = fence,
                    )
                }.shouldBeInstanceOf<ControlPlaneReleaseLeaseResponse.Forbidden>()
                val unknown4 = api.releaseLease(lease = LEASE, fence = fence)
                unknown4.shouldBeInstanceOf<ControlPlaneReleaseLeaseResponse.Forbidden>()
                broken.isBroken = true
                asOrders { api.acquireLease(lease = LEASE, body = request) }
                    .shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.ServiceUnavailable>()
                asOrders { api.releaseLease(lease = LEASE, fence = fence) }
                    .shouldBeInstanceOf<ControlPlaneReleaseLeaseResponse.ServiceUnavailable>()
                asOrders {
                    api.claim(
                        lease = LEASE,
                        key = KEY,
                        body = claim,
                    )
                }.shouldBeInstanceOf<ControlPlaneClaimResponse.ServiceUnavailable>()
                asOrders {
                    api.getRecord(
                        lease = LEASE,
                        key = "job",
                    )
                }.shouldBeInstanceOf<ControlPlaneGetRecordResponse.ServiceUnavailable>()
                asOrders {
                    api.putRecord(
                        lease = LEASE,
                        key = "job",
                        body = ControlPlaneRecordWrite(fence = fence, value = "v"),
                    )
                }.shouldBeInstanceOf<ControlPlanePutRecordResponse.ServiceUnavailable>()
                asOrders { api.deleteRecord(lease = LEASE, key = "job", fence = fence) }
                    .shouldBeInstanceOf<ControlPlaneDeleteRecordResponse.ServiceUnavailable>()
                broken.isBroken = false
                asOrders {
                    api.releaseLease(
                        lease = LEASE,
                        fence = fence,
                    )
                }.shouldBeInstanceOf<ControlPlaneReleaseLeaseResponse.NoContent>()
            }
        }

        test("answers that a write reached etcd with an unknown outcome") {
            withEtcdParts { parts, _, etcd ->
                val api = CoordinationApi { parts }
                val taken = asOrders {
                    api.acquireLease(
                        lease = LEASE,
                        body = ControlPlaneLeaseRequest(holder = "a", ttlSeconds = TTL),
                    )
                }.shouldBeInstanceOf<ControlPlaneAcquireLeaseResponse.Ok>()
                    .body
                etcd.faults.corrupt(method = "etcdserverpb.KV/Txn")
                val answer = asOrders {
                    api.putRecord(
                        lease = LEASE,
                        key = "job",
                        body = ControlPlaneRecordWrite(fence = taken.fence, value = "v"),
                    )
                }
                val refused = answer.shouldBeInstanceOf<ControlPlanePutRecordResponse.ServiceUnavailable>()
                refused.body.code shouldBe ControlPlaneErrorCode.INDETERMINATE
            }
        }
    }
})
