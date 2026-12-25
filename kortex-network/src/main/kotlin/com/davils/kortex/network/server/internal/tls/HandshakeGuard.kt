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

import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.handler.ssl.SslHandshakeCompletionEvent
import javax.net.ssl.SSLException

private const val MAX_CAUSES: Int = 16

internal class HandshakeGuard : ChannelInboundHandlerAdapter() {
    private var isEstablished: Boolean = false

    override fun userEventTriggered(ctx: ChannelHandlerContext, evt: Any) {
        if (evt is SslHandshakeCompletionEvent) isEstablished = evt.isSuccess
        ctx.fireUserEventTriggered(evt)
    }

    override fun exceptionCaught(ctx: ChannelHandlerContext, cause: Throwable) {
        val isOfTls = !isEstablished || causesOf(cause).any { found -> found is SSLException }
        if (isOfTls) ctx.close()
        if (!isOfTls) ctx.fireExceptionCaught(cause)
    }

    private fun causesOf(failure: Throwable): Sequence<Throwable> =
        generateSequence(failure, Throwable::cause).take(MAX_CAUSES)
}
