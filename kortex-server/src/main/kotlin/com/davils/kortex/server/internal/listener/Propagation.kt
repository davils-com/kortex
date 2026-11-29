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

package com.davils.kortex.server.internal.listener

import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.core.trace.TraceContext
import io.ktor.http.Headers
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.TimeSource

internal fun Application.propagate(isDeadlineHonored: Boolean, timeSource: TimeSource) {
    intercept(ApplicationCallPipeline.Setup) {
        val headers = call.request.headers
        val deadline = deadlineOf(headers, timeSource).takeIf { isDeadlineHonored }
        withContext(contextOf(traceOf(headers), deadline)) { proceed() }
    }
}

private fun contextOf(trace: TraceContext?, deadline: CallDeadline?): CoroutineContext {
    val traced: CoroutineContext = trace ?: EmptyCoroutineContext
    return traced + (deadline ?: EmptyCoroutineContext)
}

private fun traceOf(headers: Headers): TraceContext? {
    val parent = headers[TraceContext.TRACEPARENT] ?: return null
    return TraceContext.parse(traceparent = parent, tracestate = headers[TraceContext.TRACESTATE])
}

private fun deadlineOf(headers: Headers, timeSource: TimeSource): CallDeadline? {
    val header = headers[CallDeadline.HEADER] ?: return null
    return CallDeadline.parse(header = header, timeSource = timeSource)
}
