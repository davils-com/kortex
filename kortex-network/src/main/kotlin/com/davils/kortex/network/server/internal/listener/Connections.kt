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

import com.davils.kortex.network.server.internal.tls.connectionOf
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.http.HttpRequestLifecycle
import io.ktor.server.netty.NettyApplicationCall
import io.netty.channel.ChannelHandlerContext

internal fun Application.follow() {
    install(HttpRequestLifecycle) { cancelCallOnClose = true }
    intercept(ApplicationCallPipeline.Setup) { connectionOf(call)?.let(HeadersDeadline::meet) }
}

internal fun closeAfterAnswer(call: ApplicationCall) {
    val engineCall = call as? NettyApplicationCall ?: return
    afterAnswer(engineCall) { context -> context.close() }
}

internal fun closeConnectionAfterAnswer(call: ApplicationCall) {
    val engineCall = call as? NettyApplicationCall ?: return
    val connection = connectionOf(call) ?: return
    afterAnswer(engineCall) { connection.close() }
}

private fun afterAnswer(call: NettyApplicationCall, close: (ChannelHandlerContext) -> Unit) {
    val context = call.context
    val _ = call.responseWriteJob.invokeOnCompletion {
        context.executor().execute {
            context.flush()
            close(context)
        }
    }
}
