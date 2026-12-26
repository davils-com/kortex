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

import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationPlugin
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.netty.NettyApplicationCall
import io.ktor.util.AttributeKey
import io.netty.channel.Channel
import io.netty.channel.ChannelPipeline
import io.netty.handler.codec.http2.Http2StreamChannel
import io.netty.handler.ssl.SslHandler
import javax.net.ssl.SSLSession

private const val PLUGIN_NAME: String = "KortexTlsSessions"

internal val TlsSessionKey: AttributeKey<SSLSession> = AttributeKey("kortex.tls.session")

internal val TlsSessions: ApplicationPlugin<Unit> = createApplicationPlugin(PLUGIN_NAME) {
    onCall { call ->
        call.attributes.remove(TlsSessionKey)
        val session = sessionOf(call)
        if (session != null) call.attributes.put(TlsSessionKey, session)
    }
}

internal fun sessionOf(call: ApplicationCall): SSLSession? {
    val connection = connectionOf(call) ?: return null
    return sessionIn(connection.pipeline())
}

internal fun connectionOf(call: ApplicationCall): Channel? {
    val engineCall = call as? NettyApplicationCall ?: return null
    val channel = engineCall.context.channel()
    return channel.takeUnless { found -> found is Http2StreamChannel } ?: channel.parent()
}

private fun sessionIn(pipeline: ChannelPipeline): SSLSession? {
    val handler = pipeline.get(SslHandler::class.java) ?: return null
    return handler.engine().session
}
