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

package com.davils.kortex.network.client.internal

import com.davils.kapi.runtime.client.call.Call
import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.call.Timeout
import com.davils.kapi.runtime.client.pipeline.Interceptor
import com.davils.kapi.runtime.client.pipeline.RoundTrip
import com.davils.kortex.core.criticality.CallCriticality
import com.davils.kortex.core.criticality.currentCriticality
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.core.deadline.currentDeadline
import com.davils.kortex.core.trace.TraceContext
import com.davils.kortex.core.trace.currentTrace

internal class Propagation(private val timeout: () -> Timeout) : Interceptor {
    override suspend fun intercept(trip: RoundTrip): RoundTrip {
        val deadline = currentDeadline()
        if (deadline?.isExpired == true) return trip.withExchange(Exchange.Failed(CallFailure.TimedOut))
        return trip.withCall(propagated(trip.call, deadline))
    }

    private suspend fun propagated(call: Call, deadline: CallDeadline?): Call {
        val trace = currentTrace()?.child()
        val criticality = currentCriticality()
        val limit = call.timeout ?: timeout()
        return call.change {
            trace?.let { context ->
                header(name = TraceContext.TRACEPARENT, value = context.traceparent)
                if (context.state.isNotEmpty()) header(name = TraceContext.TRACESTATE, value = context.state)
            }
            deadline?.let { found ->
                header(name = CallDeadline.HEADER, value = found.header)
                val request = listOfNotNull(limit.request, found.remaining).min()
                timeout(request = request, connect = limit.connect, socket = limit.socket)
            }
            criticality?.let { found -> header(name = CallCriticality.HEADER, value = found.header) }
        }
    }

    companion object {
        const val NAME: String = "kortex-propagation"
    }
}
