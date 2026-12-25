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

@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class)

package com.davils.kortex.network.server.internal.listener

import com.davils.kaddon.core.addon.AddonContext
import com.davils.konnect.ipc.server.http.IpcHttpServer
import com.davils.konnect.ipc.server.ipcServer
import com.davils.kore.core.annotation.DavilsExperimental
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.concurrency.AdmissionGate
import com.davils.kortex.network.server.Admission
import com.davils.kortex.network.server.BootstrapListener
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.HttpListener
import com.davils.kortex.network.server.IpcListener
import com.davils.kortex.network.server.Listeners
import com.davils.kortex.network.server.MeshAuthorizer
import com.davils.kortex.network.server.MeshListener
import com.davils.kortex.network.server.OperationGuard
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.ServerConfiguration
import com.davils.kortex.network.server.internal.admission.ListenerAdmission
import com.davils.kortex.network.server.internal.admission.admissionOf
import com.davils.kortex.network.server.internal.tls.HandshakeSignals
import com.davils.kortex.network.server.internal.tls.SecureChannel
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.update
import kotlin.time.Duration

@OptIn(DavilsExperimental::class)
internal class ServerRuntime(private val configuration: ServerConfiguration) {
    private val gate: AdmissionGate = AdmissionGate()
    private val lock: Mutex = Mutex()
    private val stoppers: MutableList<suspend () -> Unit> = mutableListOf()
    private val admissions: AtomicReference<List<ListenerAdmission>> = AtomicReference(emptyList())

    val isOverloaded: Boolean get() = admissions.load().any { admission -> admission.isDegraded }

    val listeners: Listeners = Listeners()

    fun attach(scope: CoroutineScope) {
        scope.launch {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { stop() }
            }
        }
    }

    suspend fun bind(
        context: AddonContext,
        routes: List<RouteContribution>,
        authorizers: List<MeshAuthorizer> = emptyList(),
        guards: List<OperationGuard> = emptyList(),
    ) {
        configuration.http?.let { listener -> bindHttp(context, routes, listener) }
        configuration.mesh?.let { listener ->
            bindMesh(
                context = context,
                routes = routes,
                listener = listener,
                authorizers = authorizers,
                guards = guards,
            )
        }
        configuration.bootstrap?.let { listener -> bindBootstrap(context, routes, listener) }
        configuration.ipc?.let { listener -> bindIpc(context, routes, listener) }
    }

    suspend fun drain(budget: Duration) {
        gate.drain()
        withTimeoutOrNull(budget) { gate.awaitIdle() }
        stop()
    }

    private suspend fun bindHttp(context: AddonContext, routes: List<RouteContribution>, listener: HttpListener) {
        val port = bindNetwork(
            context = context,
            serving = Serving(
                exposure = Exposure.Public,
                gate = gate,
                admission = admitted(context, Exposure.Public, listener.admission),
                minimumDeadline = configuration.minimumDeadline,
                bodyTimeout = configuration.bodyTimeout,
                routes = routes,
                isSecure = listener.tls != null,
            ),
            endpoint = NetworkEndpoint(
                host = listener.host,
                port = listener.port.value,
                tls = listener.tls,
                handshakeTimeout = listener.handshakeTimeout,
            ),
        )
        listeners.bindHttp(port)
    }

    private suspend fun bindMesh(
        context: AddonContext,
        routes: List<RouteContribution>,
        listener: MeshListener,
        authorizers: List<MeshAuthorizer>,
        guards: List<OperationGuard>,
    ) {
        val port = bindNetwork(
            context = context,
            serving = Serving(
                exposure = Exposure.Mesh,
                gate = gate,
                admission = admitted(
                    context = context,
                    exposure = Exposure.Mesh,
                    settings = listener.admission,
                    guards = guards,
                ),
                minimumDeadline = configuration.minimumDeadline,
                bodyTimeout = configuration.bodyTimeout,
                routes = routes,
                isSecure = true,
                authorizers = authorizers,
                guards = guards,
            ),
            endpoint = NetworkEndpoint(
                host = listener.host,
                port = listener.port.value,
                tls = listener.context,
                handshakeTimeout = listener.handshakeTimeout,
            ),
        )
        listeners.bindMesh(port)
    }

    private suspend fun bindBootstrap(
        context: AddonContext,
        routes: List<RouteContribution>,
        listener: BootstrapListener,
    ) {
        val port = bindNetwork(
            context = context,
            serving = Serving(
                exposure = Exposure.Bootstrap,
                gate = gate,
                admission = admitted(context, Exposure.Bootstrap, Admission.BOOTSTRAP),
                minimumDeadline = configuration.minimumDeadline,
                bodyTimeout = configuration.bodyTimeout,
                routes = routes,
                isSecure = true,
            ),
            endpoint = NetworkEndpoint(
                host = listener.host,
                port = listener.port.value,
                tls = listener.context,
                handshakeTimeout = listener.handshakeTimeout,
            ),
        )
        listeners.bindBootstrap(port)
    }

    private suspend fun bindNetwork(context: AddonContext, serving: Serving, endpoint: NetworkEndpoint): Int {
        val secured = endpoint.tls?.let { tls ->
            SecureChannel(
                context = tls,
                executor = context.dispatcher.asExecutor(),
                handshakeTimeout = endpoint.handshakeTimeout,
                signals = HandshakeSignals(
                    exposure = serving.exposure,
                    events = context.events,
                    meters = context.meters,
                    timeSource = context.timeSource,
                ),
                maxHandshakes = configuration.maxHandshakes,
            )
        }
        val headersTimeout = configuration.headersTimeout
        val server = embeddedServer(Netty, configOf(context, serving)) {
            connector {
                host = endpoint.host
                port = endpoint.port
            }
            secured?.configure(this)
            val secure = channelPipelineConfig
            channelPipelineConfig = {
                addFirst(HeadersDeadline.NAME, HeadersDeadline(timeout = headersTimeout, isSecure = secured != null))
                secure()
            }
        }
        remember { server.stopSuspend(gracePeriodMillis = 0, timeoutMillis = STOP_MILLIS) }
        server.startSuspend(wait = false)
        val connectors = server.engine.resolvedConnectors()
        return connectors.first().port
    }

    private suspend fun bindIpc(context: AddonContext, routes: List<RouteContribution>, listener: IpcListener) {
        val address = listener.listenAddress
        val endpoint = ipcServer(context.dispatcher) {
            this.address = address
            access = listener.access
            maxConnections = listener.maxConnections
        }
        val serving = Serving(
            exposure = Exposure.Ipc,
            gate = gate,
            admission = admitted(context, Exposure.Ipc, listener.admission),
            minimumDeadline = configuration.minimumDeadline,
            bodyTimeout = configuration.bodyTimeout,
            routes = routes,
            isSecure = false,
        )
        val server = embeddedServer(IpcHttpServer, configOf(context, serving)) {
            server = endpoint
            requestBodyTimeout = configuration.bodyTimeout
        }
        remember { server.stopSuspend(gracePeriodMillis = 0, timeoutMillis = STOP_MILLIS) }
        server.startSuspend(wait = false)
        listeners.bindIpc(address)
    }

    private fun admitted(
        context: AddonContext,
        exposure: Exposure,
        settings: Admission,
        guards: List<OperationGuard> = emptyList(),
    ): ListenerAdmission {
        val admission = admissionOf(context = context, exposure = exposure, settings = settings, guards = guards)
        admissions.update { known -> known + admission }
        return admission
    }

    private suspend fun remember(stopper: suspend () -> Unit) {
        lock.withLock { stoppers += stopper }
    }

    private suspend fun stop() {
        val pending = lock.withLock {
            val taken = stoppers.toList()
            stoppers.clear()
            taken
        }
        gate.close()
        pending.asReversed().forEach { stopper -> stopper() }
    }

    private companion object {
        private const val STOP_MILLIS: Long = 1_000
    }
}
