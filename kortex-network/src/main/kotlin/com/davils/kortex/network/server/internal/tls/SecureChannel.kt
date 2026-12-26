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

package com.davils.kortex.network.server.internal.tls

import com.davils.kore.core.failure.isolated
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import io.ktor.server.netty.NettyApplicationEngine
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelPipeline
import io.netty.handler.codec.http.HttpServerCodec
import io.netty.handler.ssl.SslHandler
import java.util.concurrent.Executor
import javax.net.ssl.SSLEngine
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal class SecureChannel(
    private val context: TlsContext,
    private val executor: Executor,
    handshakeTimeout: Duration,
    private val signals: HandshakeSignals,
    maxHandshakes: Int = MAX_HANDSHAKES,
) {
    private val handshakes: Handshakes = Handshakes(maxHandshakes)
    private val timeout: Duration = roundedUp(handshakeTimeout)
    private val helloTimeout: Duration = minOf(a = timeout, b = HELLO_TIMEOUT)

    val inHandshake: Int get() = handshakes.running

    init {
        require(context.configuration.role == TlsRole.Server) { "A listener terminates TLS with a server context" }
        require(handshakeTimeout.isPositive()) { "The handshake timeout must be positive" }
    }

    fun configure(configuration: NettyApplicationEngine.Configuration) {
        configuration.enableHttp2 = true
        configuration.enableH2c = true
        configuration.channelPipelineConfig = { install(this) }
    }

    fun install(pipeline: ChannelPipeline) {
        val hello = HelloHandler(
            timeout = helloTimeout,
            silent = { waiting -> refused(waiting, HandshakeRefusal.Hello) },
            arrived = ::arrived,
        )
        pipeline.addFirst(GUARD_HANDLER_NAME, HandshakeGuard())
        pipeline.addFirst(HELLO_HANDLER_NAME, hello)
        val codec = pipeline.context(HttpServerCodec::class.java) ?: return
        pipeline.addAfter(codec.name(), UPGRADE_HANDLER_NAME, NoCleartextUpgrade())
    }

    private fun arrived(connection: ChannelHandlerContext) {
        val peer = connection.channel().remoteAddress()
        val refusal = handshakes.take(peer)
        if (refusal != null) return refused(connection, refusal)
        val engine = isolated { context.createEngine() }.getOrNull()
        engine?.let { created -> begin(connection, created) } ?: abandoned(connection)
    }

    private fun begin(connection: ChannelHandlerContext, engine: SSLEngine) {
        val peer = connection.channel().remoteAddress()
        val handler = SslHandler(engine, executor)
        handler.handshakeFuture().addListener { handshake ->
            handshakes.release(peer)
            if (!handshake.isSuccess) signals.refused(HandshakeRefusal.Failed)
        }
        handler.setHandshakeTimeoutMillis(timeout.inWholeMilliseconds)
        val _ = connection.pipeline().replace(HELLO_HANDLER_NAME, HANDLER_NAME, handler)
    }

    private fun abandoned(connection: ChannelHandlerContext) {
        handshakes.release(connection.channel().remoteAddress())
        refused(connection, HandshakeRefusal.Context)
    }

    private fun refused(connection: ChannelHandlerContext, refusal: HandshakeRefusal) {
        signals.refused(refusal)
        connection.close()
    }

    companion object {
        const val MAX_HANDSHAKES: Int = 256

        val HELLO_TIMEOUT: Duration = 3.seconds

        const val HANDLER_NAME: String = "kortex-tls"
        const val HELLO_HANDLER_NAME: String = "kortex-hello"
        const val GUARD_HANDLER_NAME: String = "kortex-tls-guard"
        const val UPGRADE_HANDLER_NAME: String = "kortex-no-h2c-upgrade"

        private fun roundedUp(timeout: Duration): Duration {
            val whole = timeout.inWholeMilliseconds.milliseconds
            return whole.takeIf { found -> found == timeout } ?: whole + 1.milliseconds
        }
    }
}
