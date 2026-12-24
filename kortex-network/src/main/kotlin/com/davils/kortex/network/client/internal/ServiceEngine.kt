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
import io.ktor.utils.io.InternalAPI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.toJavaDuration
import java.net.http.HttpClient as JdkHttpClient

internal class ServiceEngine(
    private val service: String,
    private val discovery: Discovery,
    private val balancer: Balancer,
    private val ejection: () -> Ejection,
    tls: TlsContext?,
    private val timeouts: Timeouts,
    private val ipcDispatcher: CoroutineDispatcher,
) : HttpClientEngineBase(ENGINE_PREFIX + service) {
    private val mesh: HttpClientEngine? = tls?.let { context -> meshEngineOf(context, timeouts.connect) }
    private val local: ConcurrentHashMap<String, HttpClientEngine> = ConcurrentHashMap()

    override val config: HttpClientEngineConfig = HttpClientEngineConfig()

    override val supportedCapabilities: Set<HttpClientEngineCapability<*>> =
        setOf(HttpTimeoutCapability, SSECapability, WebSocketCapability)

    override suspend fun execute(data: HttpRequestData): HttpResponseData {
        val endpoints = discovery.endpoints(service)
        val tried = data.attributes.getOrNull(triedKey)
        val isMeshOnly = data.isSseRequest() || data.isUpgradeRequest()
        val chosen = balancer.choose(
            endpoints = endpoints,
            isMeshOnly = isMeshOnly,
            isMeshReachable = mesh != null,
            place = Place(zone = discovery.zone, cell = discovery.cell, region = discovery.region),
            tried = tried?.endpoints.orEmpty(),
        )
            ?: throw UnreachableServiceException(service)
        tried?.add(chosen.endpoint)
        return sent(chosen, data)
    }

    override fun close() {
        super.close()
        mesh?.close()
        local.values.forEach(HttpClientEngine::close)
    }

    private suspend fun sent(state: EndpointState, data: HttpRequestData): HttpResponseData {
        state.enter()
        try {
            val response = withTimeoutOrNull(patienceOf(data)) {
                engineOf(state.endpoint).execute(rewritten(data, state.endpoint))
            } ?: throw SilentEndpointTimeoutException(service)
            val penalty = penaltyOf(response.headers)
            penalty?.let(state::penalized) ?: state.succeeded()
            return response
        } catch (failure: IOException) {
            val current = ejection()
            state.failed(limit = current.failures, ejection = current.duration)
            throw failure
        } finally {
            state.leave()
        }
    }

    private fun patienceOf(data: HttpRequestData): Duration {
        val limits = data.getCapabilityOrNull(HttpTimeoutCapability)
        val own = limits?.socketTimeoutMillis?.milliseconds ?: return timeouts.answer
        return own.coerceAtMost(timeouts.answer)
    }

    private fun engineOf(endpoint: Endpoint): HttpClientEngine = when (endpoint) {
        is Endpoint.Mesh -> checkNotNull(mesh) { "Only a reachable mesh is chosen" }
        is Endpoint.Ipc -> localOf(endpoint)
    }

    private fun localOf(endpoint: Endpoint.Ipc): HttpClientEngine =
        local.computeIfAbsent(endpoint.address.toString()) { localEngineOf(endpoint) }

    private fun localEngineOf(endpoint: Endpoint.Ipc): HttpClientEngine =
        IpcHttp.create { connector = ipcClient(ipcDispatcher) { address = endpoint.address } }

    private fun rewritten(data: HttpRequestData, endpoint: Endpoint): HttpRequestData = HttpRequestData(
        url = data.url.toward(endpoint),
        method = data.method,
        headers = data.headers,
        body = data.body,
        executionContext = data.executionContext,
        attributes = data.attributes,
    )

    private companion object {
        private const val ENGINE_PREFIX: String = "kortex-client-"

        private fun meshEngineOf(context: TlsContext, connect: Duration): HttpClientEngine = Java.create {
            protocolVersion = JdkHttpClient.Version.HTTP_2
            config {
                connectTimeout(connect.toJavaDuration())
                sslContext(context.sslContext)
                sslParameters(context.parameters())
            }
        }
    }
}
