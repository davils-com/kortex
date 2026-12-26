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

import io.netty.buffer.ByteBuf
import io.netty.channel.ChannelHandlerContext
import io.netty.handler.ssl.SslClientHelloHandler
import io.netty.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

internal class HelloHandler(
    private val timeout: Duration,
    private val silent: (ChannelHandlerContext) -> Unit,
    private val arrived: (ChannelHandlerContext) -> Unit,
) : SslClientHelloHandler<Boolean>(MAX_LENGTH) {
    private var waiting: Future<*>? = null
    private var isDecided: Boolean = false

    override fun handlerAdded(ctx: ChannelHandlerContext) {
        waiting = ctx.executor().schedule(
            { decide(ctx, isHello = false) },
            timeout.inWholeMilliseconds,
            TimeUnit.MILLISECONDS,
        )
    }

    override fun handlerRemoved0(ctx: ChannelHandlerContext) {
        waiting?.cancel(false)
        super.handlerRemoved0(ctx)
    }

    override fun lookup(ctx: ChannelHandlerContext, clientHello: ByteBuf?): Future<Boolean> =
        ctx.executor().newSucceededFuture(clientHello != null)

    override fun onLookupComplete(ctx: ChannelHandlerContext, future: Future<Boolean>) {
        decide(ctx, isHello = future.isSuccess && future.now)
    }

    private fun decide(context: ChannelHandlerContext, isHello: Boolean) {
        if (isDecided) return
        isDecided = true
        val next = arrived.takeIf { isHello } ?: silent
        next(context)
    }

    private companion object {
        private const val MAX_LENGTH: Int = 16_384
    }
}
