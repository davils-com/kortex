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

package com.davils.kortex.network.server.internal.listener

import io.netty.channel.Channel
import io.netty.channel.ChannelHandlerContext
import io.netty.channel.ChannelInboundHandlerAdapter
import io.netty.handler.ssl.SslHandshakeCompletionEvent
import io.netty.util.AttributeKey
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

private val arrived: AttributeKey<Boolean> = AttributeKey.valueOf("kortex.headers.arrived")

internal class HeadersDeadline(private val timeout: Duration, private val isSecure: Boolean) :
    ChannelInboundHandlerAdapter() {
    override fun handlerAdded(ctx: ChannelHandlerContext) {
        if (!isSecure) start(ctx)
    }

    override fun userEventTriggered(ctx: ChannelHandlerContext, evt: Any) {
        val isSecured = evt is SslHandshakeCompletionEvent && evt.isSuccess
        if (isSecured) start(ctx)
        ctx.fireUserEventTriggered(evt)
    }

    private fun start(context: ChannelHandlerContext) {
        val channel = context.channel()
        val closing = context.executor().schedule(
            { if (channel.attr(arrived).get() != true) channel.close() },
            timeout.inWholeMilliseconds,
            TimeUnit.MILLISECONDS,
        )
        channel.closeFuture().addListener { closing.cancel(false) }
    }

    companion object {
        const val NAME: String = "kortex-headers-deadline"

        fun meet(connection: Channel) {
            connection.attr(arrived).set(true)
        }
    }
}
