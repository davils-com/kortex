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

package com.davils.kortex.controlplane

import com.davils.kapi.runtime.client.call.apiCall
import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.kapi.runtime.client.stream.events
import com.davils.konnect.core.port.Port
import com.davils.kortex.controlplane.etcd.Etcd
import com.davils.kortex.controlplane.fixture.CONTROL_PLANE
import com.davils.kortex.controlplane.fixture.LOOPBACK
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaller
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.api.controlplane.client.ControlPlaneAccessClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneEndpointsClient
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSliceEvent
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRoleBinding
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRule
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetAccessPolicyResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListEndpointSlicesResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListInstancesResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRoleBindingResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRoleResult
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.server.Server
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 120_000L
private const val OBSERVER_ROLE: String = "observer"
private const val FIRST: String = "0193f0a0-0000-7000-8000-000000000001"
private const val SECOND: String = "0193f0a0-0000-7000-8000-000000000002"
private const val POLICY: String = "orders-payments"
private const val POLICY_URL: String = "https://$CONTROL_PLANE/control-plane/accesspolicies/$POLICY"

private val patience = 20.seconds
private val poll = 100.milliseconds

private suspend fun <R> withControlPlane(pki: TestPki, drain: Duration = 1.seconds, block: suspend (Int) -> R): R {
    val tls = pki.meshServer(CONTROL_PLANE)
    return withMemoryEtcd { etcd ->
        withTestService(name = CONTROL_PLANE, configure = {
            kaddon {
                install(Server) {
                    drainTimeout = drain
                    mesh {
                        host = LOOPBACK
                        port = Port(0)
                        this.tls = tls
                    }
                }
                install(Etcd) { memory(etcd) }
                install(ControlPlane) {
                    trustDomain = pki.trustDomain.name
                    admin(pki.idOf(OPERATOR).text)
                    leadership = 2.seconds
                }
            }
        }) { tested -> block(checkNotNull(checkNotNull(tested.addon(Server)).meshPort)) }
    }
}

private fun policyWith(field: String): String {
    val metadata = """"metadata":{"name":"$POLICY"}"""
    return """{$metadata,"target":"$PAYMENTS","sources":["$ORDERS"],"$field":["charge"]}"""
}

private suspend fun ServiceClients.endpointsOf(service: String): List<String> {
    val found = ControlPlaneEndpointsClient(api(CONTROL_PLANE)).listEndpointSlices()
    val listed = found as? ControlPlaneListEndpointSlicesResult.Ok ?: return emptyList()
    val slices = listed.body.items.filter { slice -> slice.service == service }
    val serving = slices.flatMap { slice -> slice.endpoints.filter { endpoint -> endpoint.conditions.serving } }
    return serving.map { endpoint -> endpoint.instance }
}

private suspend fun ServiceClients.awaitEndpoints(service: String, expected: List<String>) {
    withTimeout(patience) {
        while (endpointsOf(service) != expected) delay(poll)
    }
}

private suspend fun ServiceClients.watching(opened: CompletableDeferred<Unit>): Unit = coroutineScope {
    val api = api(CONTROL_PLANE)
    val watch = apiCall(operation = "watchEndpointSlices", method = "GET") {
        path("/control-plane/endpointslices/watch")
    }
    val events = api.events(ControlPlaneEndpointSliceEvent.serializer(), watch)
    launch { events.collect { _ -> opened.complete(Unit) } }
    var written = 0
    while (!opened.isCompleted) {
        written += 1
        val name = "0193f0a0-0000-7000-8000-" + written.toString().padStart(length = 12, padChar = '0')
        ControlPlaneInstancesClient(api).putInstance(name, instanceOf(name = name, service = ORDERS))
        delay(poll)
    }
    awaitCancellation()
}

class ControlPlaneIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a service of the mesh") {
        test("registers its instances, finds the endpoints of the ready ones and may do nothing else by default") {
            val pki = TestPki.create()
            withControlPlane(pki) { port ->
                pki.withCaller(ORDERS, port) { clients ->
                    val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
                    val endpoints = ControlPlaneEndpointsClient(clients.api(CONTROL_PLANE))
                    val watch = apiCall(
                        operation = "watchEndpointSlices",
                        method = "GET",
                    ) { path("/control-plane/endpointslices/watch") }
                    val events = clients.api(CONTROL_PLANE).events(ControlPlaneEndpointSliceEvent.serializer(), watch)
                    val first = async {
                        events
                            .filterIsInstance<StreamEvent.Item<ControlPlaneEndpointSliceEvent>>()
                            .first()
                            .value
                    }
                    val checked4 = instances
                        .putInstance(
                            FIRST,
                            instanceOf(name = FIRST, service = ORDERS),
                        )
                    checked4.shouldBeInstanceOf<ControlPlanePutInstanceResult.Ok>()
                    instances.putInstance(SECOND, instanceOf(name = SECOND, service = ORDERS, isReady = false))
                    clients.awaitEndpoints(ORDERS, listOf(FIRST))
                    withTimeout(patience) { first.await().resource?.service shouldBe ORDERS }
                    val checked3 = instances
                        .heartbeatInstance(
                            FIRST,
                        )
                    checked3.shouldBeInstanceOf<ControlPlaneHeartbeatInstanceResult.Ok>()
                    val checked2 = instances
                        .putInstance(
                            PAYMENTS,
                            instanceOf(name = PAYMENTS, service = PAYMENTS),
                        )
                    checked2.shouldBeInstanceOf<ControlPlanePutInstanceResult.Forbidden>()
                    instances.listInstances(null, null).shouldBeInstanceOf<ControlPlaneListInstancesResult.Forbidden>()
                    val sliced = endpoints.listEndpointSlices(limit = null, `continue` = null)
                    sliced.shouldBeInstanceOf<ControlPlaneListEndpointSlicesResult.Ok>()
                    instances.deleteInstance(FIRST)
                    clients.awaitEndpoints(ORDERS, emptyList())
                }
            }
        }

        test("registers no instance whose host is more than a host") {
            val pki = TestPki.create()
            withControlPlane(pki) { port ->
                pki.withCaller(ORDERS, port) { clients ->
                    val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
                    val refused = listOf("$LOOPBACK:9443/a#", "$LOOPBACK/a", "$LOOPBACK?a=b", "a@b", "a b")
                    refused.forEach { host ->
                        val instance = instanceOf(name = FIRST, service = ORDERS, host = host)
                        val answer = instances.putInstance(FIRST, instance)
                        answer.shouldBeInstanceOf<ControlPlanePutInstanceResult.BadRequest>()
                    }
                    listOf("orders-1.example", "::1").forEach { host ->
                        val instance = instanceOf(name = FIRST, service = ORDERS, host = host)
                        val answer = instances.putInstance(FIRST, instance)
                        answer.shouldBeInstanceOf<ControlPlanePutInstanceResult.Ok>()
                        instances.deleteInstance(FIRST)
                    }
                }
            }
        }

        test("may do what a binding of an admin lets it do, and loses an instance that sends no heartbeat") {
            val pki = TestPki.create()
            withControlPlane(pki) { port ->
                pki.withCaller(OPERATOR, port) { operator ->
                    val access = ControlPlaneAccessClient(operator.api(CONTROL_PLANE))
                    val rule = ControlPlaneRule(
                        kinds = listOf(ControlPlaneKind.INSTANCES),
                        verbs = listOf(ControlPlaneVerb.LIST),
                    )
                    val role = ControlPlaneRole(
                        metadata = ControlPlaneMetadata(name = OBSERVER_ROLE),
                        rules = listOf(rule),
                    )
                    access.putRole(OBSERVER_ROLE, role).shouldBeInstanceOf<ControlPlanePutRoleResult.Ok>()
                    val binding = ControlPlaneRoleBinding(
                        metadata = ControlPlaneMetadata(name = "orders-observe"),
                        role = OBSERVER_ROLE,
                        subjects = listOf(pki.idOf(ORDERS).text),
                    )
                    val checked1 = access
                        .putRoleBinding(
                            "orders-observe",
                            binding,
                        )
                    checked1.shouldBeInstanceOf<ControlPlanePutRoleBindingResult.Ok>()
                }
                pki.withCaller(ORDERS, port) { clients ->
                    val instances = ControlPlaneInstancesClient(clients.api(CONTROL_PLANE))
                    instances.putInstance(FIRST, instanceOf(name = FIRST, service = ORDERS, ttlSeconds = 2))
                    val listed1 = instances
                        .listInstances()
                        .shouldBeInstanceOf<ControlPlaneListInstancesResult.Ok>()
                    listed1.body.items.size shouldBe 1
                    clients.awaitEndpoints(ORDERS, listOf(FIRST))
                    clients.awaitEndpoints(ORDERS, emptyList())
                }
            }
        }

        test("gets no access policy whose limit is misspelled, because it would allow every operation") {
            val pki = TestPki.create()
            withControlPlane(pki) { port ->
                pki.withCaller(OPERATOR, port) { operator ->
                    val http = operator.http(CONTROL_PLANE)
                    val access = ControlPlaneAccessClient(operator.api(CONTROL_PLANE))
                    val refused = http.put(POLICY_URL) {
                        contentType(ContentType.Application.Json)
                        setBody(policyWith("operation"))
                    }
                    refused.status shouldBe HttpStatusCode.BadRequest
                    refused.bodyAsText() shouldContain "body.operation"
                    access.getAccessPolicy(POLICY).shouldBeInstanceOf<ControlPlaneGetAccessPolicyResult.NotFound>()
                    val taken = http.put(POLICY_URL) {
                        contentType(ContentType.Application.Json)
                        setBody(policyWith("operations"))
                    }
                    taken.status shouldBe HttpStatusCode.OK
                    val stored = access
                        .getAccessPolicy(POLICY)
                        .shouldBeInstanceOf<ControlPlaneGetAccessPolicyResult.Ok>()
                    stored.body.operations shouldBe listOf("charge")
                }
            }
        }

        test("holds up the stop of the control plane by no open watch") {
            val pki = TestPki.create()
            coroutineScope {
                val opened = CompletableDeferred<Unit>()
                val stopping = withControlPlane(pki, drain = patience) { port ->
                    launch { pki.withCaller(ORDERS, port) { clients -> clients.watching(opened) } }
                    withTimeout(patience) { opened.await() }
                    TimeSource.Monotonic.markNow()
                }
                stopping.elapsedNow() shouldBeLessThan patience / 2
                coroutineContext.cancelChildren()
            }
        }
    }
})
