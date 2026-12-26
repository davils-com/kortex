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

@file:OptIn(InternalAPI::class)

package com.davils.kortex.network.client.internal

import com.davils.konnect.ipc.client.http.IpcHttp
import com.davils.konnect.ipc.client.ipcClient
import com.davils.kortex.network.client.Discovery
import com.davils.kortex.network.client.Endpoint
import com.davils.kortex.network.client.Timeouts
import com.davils.kortex.network.client.UnreachableServiceException
import com.davils.kortex.network.internal.MISDIRECTED
import com.davils.kortex.network.internal.SERVICE_HEADER
import com.davils.krypt.tls.TlsContext
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineBase
import io.ktor.client.engine.HttpClientEngineCapability
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.java.Java
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.sse.SSECapability
import io.ktor.client.plugins.websocket.WebSocketCapability
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.isSseRequest
import io.ktor.client.request.isUpgradeRequest
import io.ktor.http.Headers
import io.ktor.http.headers
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.toJavaDuration
import java.net.http.HttpClient as JdkHttpClient

internal class ServiceEngine(
    private val service: String,
    private val identity: String,
    private val discovery: Discovery,
    private val balancer: Balancer,
    private val ejection: () -> Ejection,
    tls: TlsContext?,
    private val timeouts: Timeouts,
    private val ipcDispatcher: CoroutineDispatcher,
) : HttpClientEngineBase(ENGINE_PREFIX + service) {
    private val pinned: TlsContext? = tls?.withAuthorizer(ServiceAuthorizer(identity))
    private val mesh: MeshEngines? = pinned?.let { context -> MeshEngines(context, ::meshEngineOf) }
    private val local: ConcurrentHashMap<String, HttpClientEngine> = ConcurrentHashMap()

    override val config: HttpClientEngineConfig = HttpClientEngineConfig()

    override val supportedCapabilities: Set<HttpClientEngineCapability<*>> =
        setOf(HttpTimeoutCapability, SSECapability, WebSocketCapability)

    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        val route = balancer.routeOf(
            endpoints = discovery.endpoints(service),
            isMeshOnly = isMeshOnly(data),
            isMeshReachable = mesh != null,
            place = Place(zone = discovery.zone, cell = discovery.cell, region = discovery.region),
        )
        val tried = data.attributes.getOrNull(triedKey) ?: Tried()
        val chosen = balancer.choose(route, tried.endpoints) ?: throw UnreachableServiceException(service)
        tried.add(chosen.endpoint)
        tried.isRoomElsewhere = false
        pinned?.parameters()
        val response = sent(chosen, data)
        tried.isRoomElsewhere = isRefused(response.headers) && route.hasHealthyBesides(tried.endpoints)
        return response
    }

    override fun close() {
        super.close()
        mesh?.close()
        local.values.forEach(HttpClientEngine::close)
    }

    private suspend fun sent(state: EndpointState, data: HttpRequestData): HttpResponseData {
        val call = currentCoroutineContext().job
        val line = mesh?.takeIf { state.endpoint is Endpoint.Mesh }?.engine()
        val transfer = state.transfer()
        var isDecided = false
        state.enter()
        try {
            val response = answered(state = state, line = line, data = data, transfer = transfer)
            isDecided = true
            val penalty = penaltyOf(response.headers)
            penalty?.let(state::penalized) ?: state.succeeded()
            return response
        } catch (failure: StalledBodyTimeoutException) {
            isDecided = true
            throw failure
        } catch (failure: IOException) {
            isDecided = true
            failed(state)
            line?.takeIf { isSilence(failure) }?.let { known -> leaveSilent(known, state, transfer.movedAt) }
            throw failure
        } finally {
            state.leave()
            if (!isDecided && isSilenced(call, transfer)) silent(state, line, transfer)
        }
    }

    private fun isMeshOnly(data: HttpRequestData): Boolean =
        data.isSseRequest() || data.isUpgradeRequest() || meshOnlyKey in data.attributes

    private fun isSilence(failure: IOException): Boolean = failure is SilentEndpointTimeoutException

    private fun silent(state: EndpointState, line: MeshEngine?, transfer: Transfer) {
        failed(state)
        line?.let { known -> leaveSilent(known, state, transfer.movedAt) }
    }

    private fun leaveSilent(line: MeshEngine, state: EndpointState, sent: ComparableTimeMark) {
        val isDead = state.health.isDead(over = line.generation, sent = sent, limit = timeouts.answer)
        if (isDead) mesh?.replace(line)
    }

    private fun failed(state: EndpointState) {
        val current = ejection()
        state.failed(limit = current.failures, ejection = current.duration)
    }

    private suspend fun answered(
        state: EndpointState,
        line: MeshEngine?,
        data: HttpRequestData,
        transfer: Transfer,
    ): HttpResponseData {
        val endpoint = state.endpoint
        val engine = line?.engine ?: localOf(endpoint)
        val request = rewritten(data, endpoint, transfer)
        val response = withinStandstill(transfer, patienceOf(data), { standstillOf(transfer) }) {
            engine.execute(request)
        }
        line?.let { known -> state.health.answered(known.generation) }
        if (isMisdirected(endpoint, response)) throw MisdirectedEndpointException(service)
        return response
    }

    private fun standstillOf(transfer: Transfer): IOException {
        val stalled = StalledBodyTimeoutException(service).takeIf { transfer.isSourceDue }
        return stalled ?: SilentEndpointTimeoutException(service)
    }

    private fun isMisdirected(endpoint: Endpoint, response: HttpResponseData): Boolean {
        val isRefused = response.statusCode.value == MISDIRECTED && response.headers.contains(SERVICE_HEADER)
        return endpoint is Endpoint.Ipc && isRefused
    }

    private fun patienceOf(data: HttpRequestData): Duration {
        val limits = data.getCapabilityOrNull(HttpTimeoutCapability)
        val own = limits?.socketTimeoutMillis?.milliseconds ?: return timeouts.answer
        return own.coerceAtMost(timeouts.answer)
    }

    private fun localOf(endpoint: Endpoint): HttpClientEngine {
        check(endpoint is Endpoint.Ipc) { "Only a reachable mesh is chosen" }
        return local.computeIfAbsent(endpoint.address.toString()) { localEngineOf(endpoint) }
    }

    private fun localEngineOf(endpoint: Endpoint.Ipc): HttpClientEngine =
        IpcHttp.create { connector = ipcClient(ipcDispatcher) { address = endpoint.address } }

    private fun meshEngineOf(context: TlsContext): HttpClientEngine = Java.create {
        protocolVersion = JdkHttpClient.Version.HTTP_2
        config {
            proxy(JdkHttpClient.Builder.NO_PROXY)
            connectTimeout(timeouts.connect.toJavaDuration())
            sslContext(context.sslContext)
            sslParameters(context.parameters())
        }
    }

    private fun rewritten(data: HttpRequestData, endpoint: Endpoint, transfer: Transfer): HttpRequestData {
        val scope = CoroutineScope(coroutineContext + data.executionContext)
        return HttpRequestData(
            url = data.url.toward(endpoint),
            method = data.method,
            headers = addressed(data.headers, endpoint),
            body = TransferredBody.of(content = data.body, transfer = transfer, scope = scope),
            executionContext = data.executionContext,
            attributes = data.attributes,
        )
    }

    private fun addressed(headers: Headers, endpoint: Endpoint): Headers {
        if (endpoint is Endpoint.Mesh) return headers
        return headers {
            appendAll(headers)
            set(name = SERVICE_HEADER, value = identity)
        }
    }

    private companion object {
        private const val ENGINE_PREFIX: String = "kortex-client-"
    }
}
