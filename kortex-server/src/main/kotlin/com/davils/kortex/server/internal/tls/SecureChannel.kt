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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.server.internal.tls

import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import io.ktor.server.netty.NettyApplicationEngine
import io.netty.channel.ChannelPipeline
import io.netty.handler.codec.http.HttpServerCodec
import io.netty.handler.ssl.SslHandler
import java.util.concurrent.Executor
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.decrementAndFetch
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.time.Duration

internal class SecureChannel(
    private val context: TlsContext,
    private val executor: Executor,
    private val handshakeTimeout: Duration,
    private val maxHandshakes: Int = MAX_HANDSHAKES,
) {
    private val handshaking: AtomicInt = AtomicInt(0)

    val inHandshake: Int get() = handshaking.load()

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
        val isAdmitted = handshaking.incrementAndFetch() <= maxHandshakes
        if (!isAdmitted) return refused(pipeline)
        val handler = SslHandler(context.createEngine(), executor)
        handler.handshakeFuture().addListener { handshaking.decrementAndFetch() }
        handler.setHandshakeTimeoutMillis(handshakeTimeout.inWholeMilliseconds)
        pipeline.addFirst(HANDLER_NAME, handler)
        val codec = pipeline.context(HttpServerCodec::class.java) ?: return
        pipeline.addAfter(codec.name(), UPGRADE_HANDLER_NAME, NoCleartextUpgrade())
    }

    private fun refused(pipeline: ChannelPipeline) {
        handshaking.decrementAndFetch()
        pipeline.channel().close()
    }

    companion object {
        const val MAX_HANDSHAKES: Int = 256

        const val HANDLER_NAME: String = "kortex-tls"
        const val UPGRADE_HANDLER_NAME: String = "kortex-no-h2c-upgrade"
    }
}
