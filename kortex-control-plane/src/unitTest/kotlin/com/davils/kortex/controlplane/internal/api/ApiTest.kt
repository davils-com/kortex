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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.PAYMENTS_ID
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.policyOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.staged.stagedOf
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEventType
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStaging
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteAccessPolicyResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRoleBindingResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRoleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDrainInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetAccessPolicyResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetEndpointSliceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRoleBindingResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRoleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListAccessPoliciesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListInstancesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListRoleBindingsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListRolesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutAccessPolicyResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRoleBindingResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRoleResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchAccessPoliciesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchEndpointSlicesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchInstancesResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchRoleBindingsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchRolesResponse
import com.davils.kortex.network.server.PeerCertificate
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.first
import kotlinx.io.bytestring.encodeToByteString
import java.util.concurrent.CopyOnWriteArrayList

private const val OBSERVER: String = "observer"
private const val WRITER: String = "writer"
private const val LEASELESS: String = "leaseless"
private const val STAGED: Int = 3

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

private suspend fun <R> asPayments(block: suspend () -> R): R = withPrincipal(principal(PAYMENTS_ID)) { block() }

private const val SPEC_TIMEOUT: Long = 60_000L

class ApiTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the instances") {
        test("are renewed with one call of etcd and nothing else once the cache holds them") {
            withCaches { parts ->
                val api = InstancesApi { parts }
                asOrders { api.putInstance(FIRST, instanceOf(FIRST)) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>()
                awaitThat { parts.instanceCache.storedOf(FIRST)?.lease != null }
                val counted = parts.client as BrokenEtcd
                counted.forgetCalls()
                asOrders { api.heartbeatInstance(FIRST, null) }
                    .shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Ok>()
                counted.calls shouldBe mapOf("keepAlive" to 1)
            }
        }

        test("are refused past the limit of their service, which is reported once, and not to another service") {
            val events = CopyOnWriteArrayList<ControlPlaneEvent>()
            withCaches(report = events::add, maxInstances = 1) { parts ->
                val api = InstancesApi { parts }
                val first = asOrders { api.putInstance(FIRST, instanceOf(FIRST)) }
                val kept = first.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>().body
                awaitThat { parts.instanceCache.storedOf(FIRST) != null }
                repeat(2) {
                    asOrders { api.putInstance(SECOND, instanceOf(SECOND)) }
                        .shouldBeInstanceOf<ControlPlanePutInstanceResponse.ServiceUnavailable>()
                }
                asOrders { api.putInstance(FIRST, kept) }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>()
                asPayments { api.putInstance(PAYMENTS, instanceOf(PAYMENTS, service = PAYMENTS)) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>()
                val limited = events.filterIsInstance<ControlPlaneEvent.InstanceLimitReached>()
                limited.map { event -> event.toString() } shouldBe listOf("InstanceLimitReached($ORDERS, limit=1)")
            }
        }

        test("are written, renewed and removed by their own service and refused to every other one") {
            withParts { parts, broken ->
                val api = InstancesApi { parts }
                asOrders {
                    api.putInstance(
                        FIRST,
                        instanceOf(FIRST),
                    )
                }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>()
                val written = asOrders {
                    api.getInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Ok>().body
                val accepted = asOrders { api.putInstance(FIRST, written) }
                val stamped = accepted.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>().body
                stamped.status.locality?.cell shouldBe "default"
                val elsewhere = written.copy(spec = written.spec.copy(zone = "zone-z"))
                asOrders { api.putInstance(FIRST, elsewhere) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.BadRequest>()
                asOrders {
                    api.putInstance(
                        FIRST,
                        written,
                    )
                }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Conflict>()
                asOrders {
                    api.putInstance(
                        SECOND,
                        instanceOf(FIRST),
                    )
                }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.BadRequest>()
                asPayments { api.putInstance(FIRST, instanceOf(FIRST, service = PAYMENTS)) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.Forbidden>()
                asOrders { api.putInstance(PAYMENTS, instanceOf(PAYMENTS, service = PAYMENTS)) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.Forbidden>()
                asPayments {
                    api.getInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Forbidden>()
                asPayments {
                    api.getInstance(
                        SECOND,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Forbidden>()
                asOperator {
                    api.getInstance(
                        SECOND,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetInstanceResponse.NotFound>()
                asOrders {
                    api.heartbeatInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Ok>()
                asPayments {
                    api.heartbeatInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Forbidden>()
                asOrders {
                    api.listInstances(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListInstancesResponse.Forbidden>()
                val listed1 = asOperator { api.listInstances(null, null, null) }
                    .shouldBeInstanceOf<ControlPlaneListInstancesResponse.Ok>()
                listed1.body.items.size shouldBe 1
                asOrders { api.watchInstances(null) }.shouldBeInstanceOf<ControlPlaneWatchInstancesResponse.Forbidden>()
                val watched = asOperator {
                    api.watchInstances(
                        0L,
                    )
                }.shouldBeInstanceOf<ControlPlaneWatchInstancesResponse.Ok>()
                watched.items.first().name shouldBe FIRST
                parts.instances.put(instanceOf(LEASELESS))
                asOrders { api.heartbeatInstance(LEASELESS, null) }
                    .shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.NotFound>()
                val leaseless = checkNotNull(parts.instances.get(LEASELESS).getOrNull()).resource
                asOrders {
                    api.putInstance(
                        LEASELESS,
                        leaseless,
                    )
                }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>()
                asOperator { api.heartbeatInstance(LEASELESS, null) }
                    .shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Ok>()
                broken.failing = setOf("grant")
                asOrders {
                    api.putInstance(
                        SECOND,
                        instanceOf(SECOND),
                    )
                }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.ServiceUnavailable>()
                broken.failing = setOf("keepAlive")
                asOrders {
                    api.heartbeatInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.ServiceUnavailable>()
                broken.failing = setOf("range")
                asOperator { api.listInstances(null, null, null) }
                    .shouldBeInstanceOf<ControlPlaneListInstancesResponse.ServiceUnavailable>()
                asOperator {
                    api.getInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetInstanceResponse.ServiceUnavailable>()
                broken.failing = emptySet()
                asPayments {
                    api.deleteInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteInstanceResponse.Forbidden>()
                asOrders {
                    api.deleteInstance(
                        FIRST,
                        1L,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteInstanceResponse.Conflict>()
                asOrders {
                    api.deleteInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteInstanceResponse.NoContent>()
                asOperator {
                    api.deleteInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteInstanceResponse.NotFound>()
                asOrders { api.heartbeatInstance(FIRST, null) }
                    .shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.NotFound>()
                asOrders {
                    api.getInstance(
                        FIRST,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Forbidden>()
                api.heartbeatInstance(FIRST, null).shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Forbidden>()
                val checked2 = parts.instances
                    .put(
                        instanceOf(SECOND),
                    )
                checked2.shouldBeInstanceOf<Outcome.Success<*>>()
                asOrders {
                    api.heartbeatInstance(
                        SECOND,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.NotFound>()
                asOrders {
                    api.putInstance(
                        SECOND,
                        instanceOf(SECOND),
                    )
                }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Conflict>()
                val kept = asOrders {
                    api.getInstance(
                        SECOND,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Ok>().body
                asOrders { api.putInstance(SECOND, kept) }.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Ok>()
                val checked1 = api
                    .putInstance(
                        FIRST,
                        instanceOf(FIRST),
                    )
                checked1.shouldBeInstanceOf<ControlPlanePutInstanceResponse.Forbidden>()
                api.getInstance(SECOND, null).shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Forbidden>()
                api.getInstance(FIRST, null).shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Forbidden>()
                val read = parts.client.kv.get("/".encodeToByteString())
                val current = read.header.revision
                parts.client.kv.compact(current)
                val cancelled = asOperator {
                    api.watchInstances(
                        0L,
                    )
                }.shouldBeInstanceOf<ControlPlaneWatchInstancesResponse.Ok>()
                cancelled.items.first().type shouldBe ControlPlaneEventType.CANCELLED
                broken.isBroken = true
                asOperator {
                    api.deleteInstance(
                        SECOND,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteInstanceResponse.ServiceUnavailable>()
            }
        }
    }

    context("the signals of an instance") {
        test("are kept only while its own service stages a config") {
            withCaches { parts ->
                val api = InstancesApi { parts }
                val signals = ControlPlaneSignals(requests = 1L, errors = 0L)
                asOrders { api.putInstance(FIRST, instanceOf(FIRST)) }
                val staged = ControlPlaneConfig(
                    metadata = ControlPlaneMetadata(name = "clients"),
                    service = PAYMENTS,
                    section = "clients",
                    patch = emptyMap(),
                    staged = ControlPlaneStaging(steps = listOf(1)),
                )
                val foreign = stagedOf(body = staged, stored = null, revision = 0L)
                val plain = staged.copy(metadata = ControlPlaneMetadata(name = "plain"), service = ORDERS)
                parts.configs.put(foreign)
                parts.configs.put(plain.copy(staged = null))
                awaitThat { parts.configCache.snapshot.items.size == 2 && parts.instanceCache.storedOf(FIRST) != null }
                asOrders { api.heartbeatInstance(FIRST, signals) }
                    .shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Ok>()
                parts.signals.all().getOrNull() shouldBe emptyMap()
                parts.configs.put(foreign.copy(metadata = ControlPlaneMetadata(name = "own"), service = ORDERS))
                awaitThat { parts.configCache.snapshot.items.size == STAGED }
                asOrders { api.heartbeatInstance(FIRST, signals) }
                    .shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResponse.Ok>()
                parts.signals.all().getOrNull() shouldBe mapOf(FIRST to signals)
            }
        }
    }

    context("an instance that is asked for by nobody") {
        test("is not drained, and one whose endpoint names another instance is not registered") {
            withParts { parts, _ ->
                val api = InstancesApi { parts }
                asOrders { api.putInstance(FIRST, instanceOf(FIRST)) }
                api.drainInstance(FIRST).shouldBeInstanceOf<ControlPlaneDrainInstanceResponse.Forbidden>()
                val kept = parts.instances.get(FIRST).getOrNull()
                kept?.run { resource.status.draining } shouldBe null
                val renamed = instanceOf(FIRST).copy(metadata = ControlPlaneMetadata(name = SECOND))
                asOrders { api.putInstance(SECOND, renamed) }
                    .shouldBeInstanceOf<ControlPlanePutInstanceResponse.BadRequest>()
            }
        }
    }

    context("an instance while etcd cannot be reached") {
        test("is unavailable to its own service, which is not refused") {
            withParts { parts, broken ->
                val api = InstancesApi { parts }
                asOrders { api.putInstance(FIRST, instanceOf(FIRST)) }
                asOrders { api.getInstance(SECOND, null) }
                    .shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Forbidden>()
                broken.isBroken = true
                asOrders { api.getInstance(FIRST, null) }
                    .shouldBeInstanceOf<ControlPlaneGetInstanceResponse.ServiceUnavailable>()
                asOrders { api.deleteInstance(FIRST, null) }
                    .shouldBeInstanceOf<ControlPlaneDeleteInstanceResponse.ServiceUnavailable>()
                api.getInstance(FIRST, null).shouldBeInstanceOf<ControlPlaneGetInstanceResponse.Forbidden>()
            }
        }
    }

    context("the endpoints") {
        test("are read by every service of the trust domain and by nobody else") {
            withParts { parts, broken ->
                val api = EndpointsApi { parts }
                val anonymous = api.listEndpointSlices(limit = null, `continue` = null, null)
                anonymous.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Forbidden>()
                asOrders {
                    api.listEndpointSlices(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.Ok>()
                asOrders {
                    api.getEndpointSlice(
                        PAYMENTS,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetEndpointSliceResponse.NotFound>()
                asOrders {
                    api.watchEndpointSlices(
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneWatchEndpointSlicesResponse.Ok>()
                withPrincipal(principal("spiffe://foreign.test/service/orders")) { api.watchEndpointSlices(null) }
                    .shouldBeInstanceOf<ControlPlaneWatchEndpointSlicesResponse.Forbidden>()
                broken.isBroken = true
                asOrders { api.listEndpointSlices(null, null, null) }
                    .shouldBeInstanceOf<ControlPlaneListEndpointSlicesResponse.ServiceUnavailable>()
            }
        }
    }

    context("the roles, bindings and policies") {
        test("are written by an admin, let a bound service do what its role names and are read by nobody else") {
            withParts { parts, broken ->
                val api = AccessApi { parts }
                val role = roleOf(OBSERVER, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST)
                asOrders { api.putRole(OBSERVER, role) }.shouldBeInstanceOf<ControlPlanePutRoleResponse.Forbidden>()
                asOperator { api.putRole(OBSERVER, role) }.shouldBeInstanceOf<ControlPlanePutRoleResponse.Ok>()
                asOperator { api.putRole(OBSERVER, role) }.shouldBeInstanceOf<ControlPlanePutRoleResponse.Conflict>()
                asOperator { api.putRole("other", role) }.shouldBeInstanceOf<ControlPlanePutRoleResponse.BadRequest>()
                asOrders {
                    api.listRoles(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRolesResponse.Forbidden>()
                val binding = bindingOf(name = OBSERVER, role = OBSERVER, subject = ORDERS_ID)
                asOperator {
                    api.putRoleBinding(
                        OBSERVER,
                        binding,
                    )
                }.shouldBeInstanceOf<ControlPlanePutRoleBindingResponse.Ok>()
                val listed2 = asOrders {
                    api.listRoles(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRolesResponse.Ok>()
                listed2.body.items.size shouldBe 1
                asOrders { api.getRole(OBSERVER, null) }.shouldBeInstanceOf<ControlPlaneGetRoleResponse.Forbidden>()
                asOperator { api.getRole(OBSERVER, null) }.shouldBeInstanceOf<ControlPlaneGetRoleResponse.Ok>()
                asOperator { api.watchRoles(null) }.shouldBeInstanceOf<ControlPlaneWatchRolesResponse.Ok>()
                asOperator {
                    api.listRoleBindings(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRoleBindingsResponse.Ok>()
                asOperator {
                    api.getRoleBinding(
                        OBSERVER,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetRoleBindingResponse.Ok>()
                asOperator {
                    api.watchRoleBindings(
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneWatchRoleBindingsResponse.Ok>()
                val policy = policyOf(OBSERVER)
                asOperator {
                    api.putAccessPolicy(
                        OBSERVER,
                        policy,
                    )
                }.shouldBeInstanceOf<ControlPlanePutAccessPolicyResponse.Ok>()
                asPayments {
                    api.listAccessPolicies(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListAccessPoliciesResponse.Ok>()
                asPayments {
                    api.getAccessPolicy(
                        OBSERVER,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneGetAccessPolicyResponse.Ok>()
                asPayments {
                    api.watchAccessPolicies(
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneWatchAccessPoliciesResponse.Ok>()
                asPayments {
                    api.deleteAccessPolicy(
                        OBSERVER,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteAccessPolicyResponse.Forbidden>()
                asOperator {
                    api.deleteAccessPolicy(
                        OBSERVER,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteAccessPolicyResponse.NoContent>()
                asOperator {
                    api.deleteRoleBinding(
                        OBSERVER,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteRoleBindingResponse.NoContent>()
                asOperator {
                    api.deleteRole(
                        OBSERVER,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteRoleResponse.NoContent>()
                asOperator {
                    api.deleteRole(
                        OBSERVER,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteRoleResponse.NotFound>()
                val writer = roleOf(WRITER, ControlPlaneKind.ROLES, ControlPlaneVerb.PUT)
                asOperator { api.putRole(WRITER, writer) }
                asOperator {
                    api.putRoleBinding(
                        WRITER,
                        bindingOf(name = WRITER, role = WRITER, subject = ORDERS_ID),
                    )
                }
                asOrders {
                    api.listRoles(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRolesResponse.Forbidden>()
                asOrders {
                    api.listRoleBindings(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRoleBindingsResponse.Forbidden>()
                broken.rangesBeforeFailure = 1
                asOrders {
                    api.listRoles(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRolesResponse.ServiceUnavailable>()
                broken.rangesBeforeFailure = 0
                asOrders {
                    api.listRoles(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRolesResponse.ServiceUnavailable>()
                broken.rangesBeforeFailure = Int.MAX_VALUE
                val callers = listOf(
                    "spiffe://kortex.test/agent/a",
                    "spiffe://kortex.test/service/a/b",
                    "spiffe://kortex.test/x/y",
                )
                callers.map { id -> parts.authorizer.callerOf(id)?.service } shouldBe listOf(null, null, null)
            }
        }

        test("page their lists and refuse an instance more watches than it may hold, but not another one") {
            withCaches { parts ->
                val api = InstancesApi { parts }
                asOrders {
                    api.putInstance(FIRST, instanceOf(FIRST))
                    api.putInstance(SECOND, instanceOf(SECOND))
                }
                val first = asOperator { api.listInstances(1, null, null) }
                val firstPage = first.shouldBeInstanceOf<ControlPlaneListInstancesResponse.Ok>().body
                firstPage.items.map { instance -> instance.metadata.name } shouldBe listOf(FIRST)
                val token = checkNotNull(firstPage.`continue`)
                val second = asOperator { api.listInstances(1, token, null) }
                second.shouldBeInstanceOf<ControlPlaneListInstancesResponse.Ok>().body.`continue` shouldBe null
                asOperator {
                    api.listInstances(
                        1,
                        "expired",
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListInstancesResponse.Gone>()
                repeat(Watchers.MAX_PER_INSTANCE) { _ ->
                    asOperator { api.watchInstances(null) }.shouldBeInstanceOf<ControlPlaneWatchInstancesResponse.Ok>()
                }
                val refused = asOperator { api.watchInstances(null) }
                refused.shouldBeInstanceOf<ControlPlaneWatchInstancesResponse.TooManyRequests>().retryAfter shouldBe
                    RETRY_SECONDS
                val other = principal(OPERATOR) { attribute(name = PeerCertificate.SERIAL, value = "2") }
                val admitted = withPrincipal(other) { api.watchInstances(null) }
                admitted.shouldBeInstanceOf<ControlPlaneWatchInstancesResponse.Ok>()
            }
        }
    }
})
