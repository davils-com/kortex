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

package com.davils.kortex.network.server.internal.tls.fixture

import com.davils.kapi.runtime.server.Kapi
import com.davils.kapi.runtime.server.mount
import com.davils.kollect.core.meterRegistry
import com.davils.kortex.network.api.system.server.SystemInfoRoutes
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.internal.tls.HandshakeSignals
import com.davils.kortex.network.server.internal.tls.SecureChannel
import com.davils.kortex.network.server.internal.tls.TlsSessionKey
import com.davils.kortex.network.server.internal.tls.TlsSessions
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.peer.PeerIdentity
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.netty.NettyApplicationEngine
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal const val LOOPBACK: String = "127.0.0.1"
internal const val PEER_PATH: String = "/peer"
internal const val INFO_PATH: String = "/info"
internal const val SERVICE_NAME: String = "orders"
internal const val SERVICE_VERSION: String = "1.4.0"
internal const val SERVICE_INSTANCE: String = "019ad1e0-0000-7000-8000-00000000000a"

private const val STOP_MILLIS: Long = 1_000
private const val HANDSHAKE_SECONDS: Int = 5

private fun Application.module() {
    install(TlsSessions)
    install(Kapi)
    routing {
        get(PEER_PATH) {
            val session = call.attributes.getOrNull(TlsSessionKey)
            val identity = session?.let(PeerIdentity::of)
            call.respondText(identity?.uris.orEmpty().joinToString())
        }
        mount(SystemInfoRoutes(Identified))
    }
}

private suspend fun started(configure: NettyApplicationEngine.Configuration.() -> Unit): Listener {
    val server = embeddedServer(
        factory = Netty,
        configure = {
            connector {
                host = LOOPBACK
                port = 0
            }
            configure()
        },
        module = Application::module,
    )
    server.startSuspend(wait = false)
    val connectors = server.engine.resolvedConnectors()
    return Listener(server = server, port = connectors.first().port)
}

internal suspend fun withListener(
    context: TlsContext?,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    block: suspend (Listener) -> Unit,
) {
    val channel = context?.let { tls ->
        SecureChannel(
            context = tls,
            executor = dispatcher.asExecutor(),
            handshakeTimeout = HANDSHAKE_SECONDS.seconds,
            signals = HandshakeSignals(
                exposure = Exposure.Public,
                events = null,
                meters = meterRegistry(),
                timeSource = TimeSource.Monotonic,
            ),
        )
    }
    val listener = started { channel?.configure(this) }
    try {
        block(listener)
    } finally {
        withContext(NonCancellable) {
            listener.server.stopSuspend(gracePeriodMillis = 0, timeoutMillis = STOP_MILLIS)
        }
    }
}
