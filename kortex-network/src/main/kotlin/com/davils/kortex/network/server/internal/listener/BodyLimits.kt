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

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.PipelineCall
import io.ktor.server.application.call
import io.ktor.server.request.ApplicationReceivePipeline
import io.ktor.server.request.httpVersion
import io.ktor.server.response.respond
import io.ktor.util.AttributeKey
import io.ktor.util.pipeline.PipelineContext
import io.ktor.utils.io.ByteReadChannel
import kotlin.time.Duration
import kotlin.time.TimeSource

private const val HTTP_1: String = "HTTP/1"
private const val CLOSE: String = "close"

private val limitKey: AttributeKey<BodyLimit> = AttributeKey("kortex.body.limit")

internal fun Application.limitBody(timeout: Duration, timeSource: TimeSource) {
    intercept(ApplicationCallPipeline.Setup) {
        val limit = BodyLimit(timeout, timeSource)
        call.attributes.put(limitKey, limit)
        val isMet = limit.met { proceed() }
        if (!isMet) timedOut(this)
    }
    receivePipeline.intercept(ApplicationReceivePipeline.Before) { content ->
        val limit = context.attributes.getOrNull(limitKey)
        val body = content as? ByteReadChannel
        if (limit != null && body != null) proceedWith(limit.limited(body))
    }
}

private suspend fun timedOut(context: PipelineContext<Unit, PipelineCall>) {
    val call = context.call
    val response = call.response
    if (!response.isCommitted) {
        val isPersistent = call.request.httpVersion.startsWith(HTTP_1)
        if (isPersistent) response.headers.append(name = HttpHeaders.Connection, value = CLOSE)
        call.respond(HttpStatusCode.RequestTimeout)
    }
    closeAfterAnswer(call)
    context.finish()
}
