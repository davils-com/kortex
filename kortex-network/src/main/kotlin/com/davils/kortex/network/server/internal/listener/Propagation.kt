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

import com.davils.kore.core.concurrency.Criticality
import com.davils.kortex.core.Rejection
import com.davils.kortex.core.criticality.CallCriticality
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.core.trace.TraceContext
import io.ktor.http.Headers
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.PipelineCall
import io.ktor.server.application.call
import io.ktor.server.response.respond
import io.ktor.util.pipeline.PipelineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.time.Duration
import kotlin.time.TimeSource

internal fun Application.propagate(isDeadlineHonored: Boolean, minimumDeadline: Duration, timeSource: TimeSource) {
    intercept(ApplicationCallPipeline.Setup) {
        val headers = call.request.headers
        val deadline = deadlineOf(headers, timeSource).takeIf { isDeadlineHonored }
        val isTooLate = deadline != null && deadline.remaining < minimumDeadline
        if (isTooLate) reject(context = this, status = HttpStatusCode.GatewayTimeout, rejection = Rejection.Deadline)
        val criticality = criticalityOf(headers).takeIf { isDeadlineHonored }
        val context = contextOf(traceOf(headers), deadline) + (criticality ?: EmptyCoroutineContext)
        if (!isTooLate) withContext(context) { bounded(context = this@intercept, deadline = deadline) }
    }
}

private suspend fun bounded(context: PipelineContext<Unit, PipelineCall>, deadline: CallDeadline?) {
    if (deadline == null) return context.proceed()
    val finished = withTimeoutOrNull(deadline.remaining) { context.proceed() }
    val call = context.call
    if (finished != null || call.response.isCommitted) return
    call.respond(HttpStatusCode.GatewayTimeout)
    context.finish()
}

private fun contextOf(trace: TraceContext?, deadline: CallDeadline?): CoroutineContext {
    val traced: CoroutineContext = trace ?: EmptyCoroutineContext
    return traced + (deadline ?: EmptyCoroutineContext)
}

private fun criticalityOf(headers: Headers): CallCriticality? {
    val requested = headers[CallCriticality.HEADER]?.let(CallCriticality::parse) ?: return null
    return CallCriticality(requested.level.atMost(Criticality.Critical))
}

internal fun traceOf(headers: Headers): TraceContext? {
    val parent = headers[TraceContext.TRACEPARENT] ?: return null
    val states = headers.getAll(TraceContext.TRACESTATE)
    return TraceContext.parse(traceparent = parent, tracestate = states?.joinToString(","))
}

private fun deadlineOf(headers: Headers, timeSource: TimeSource): CallDeadline? {
    val header = headers[CallDeadline.HEADER] ?: return null
    return CallDeadline.parse(header = header, timeSource = timeSource)
}
