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
import io.netty.handler.codec.http.HttpHeaderNames
import io.netty.handler.codec.http.HttpRequest

private const val CLEARTEXT: String = "h2c"
private const val SETTINGS_HEADER: String = "http2-settings"

internal class NoCleartextUpgrade : ChannelInboundHandlerAdapter() {
    override fun channelRead(ctx: ChannelHandlerContext, msg: Any) {
        val request = msg as? HttpRequest
        request?.let(::withoutCleartextUpgrade)
        ctx.fireChannelRead(msg)
    }

    private fun withoutCleartextUpgrade(request: HttpRequest) {
        val headers = request.headers()
        val upgrades = headers.getAll(HttpHeaderNames.UPGRADE).flatMap { upgrade -> upgrade.split(',') }
        val isCleartext = upgrades.any { token -> token.trim().equals(CLEARTEXT, ignoreCase = true) }
        headers.remove(SETTINGS_HEADER)
        if (isCleartext) headers.remove(HttpHeaderNames.UPGRADE)
    }
}
