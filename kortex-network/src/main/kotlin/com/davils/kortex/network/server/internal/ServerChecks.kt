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

package com.davils.kortex.network.server.internal

import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.network.server.HttpListenerBuilder
import com.davils.kortex.network.server.IpcListenerBuilder
import com.davils.kortex.network.server.ServerBuilder
import com.davils.kortex.network.server.ViolationCodes
import kotlin.reflect.KProperty0
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val HANDSHAKE_MESSAGE: String = "must be at least a millisecond and at most a minute"
private const val CONNECTIONS_MESSAGE: String = "must be between 1 and ${IpcListenerBuilder.MAX_CONNECTIONS}"
private const val DRAIN_MESSAGE: String = "must be positive and at most five minutes"
private const val MINIMUM_MESSAGE: String = "must be between zero and ten seconds"

private val shortestTimeout: Duration = 1.milliseconds

internal fun ValidationScope.checkHandshakeTimeout(timeout: KProperty0<Duration>) {
    val limits = HttpListenerBuilder.MIN_HANDSHAKE_TIMEOUT..HttpListenerBuilder.MAX_HANDSHAKE_TIMEOUT
    val isFitting = timeout.get() in limits
    if (!isFitting) fail(timeout, HANDSHAKE_MESSAGE, ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.checkConnections(connections: KProperty0<Int>) {
    val isFitting = connections.get() in 1..IpcListenerBuilder.MAX_CONNECTIONS
    if (!isFitting) fail(connections, CONNECTIONS_MESSAGE, ViolationCodes.INVALID_ADDRESS)
}

internal fun ValidationScope.checkDraining(drain: KProperty0<Duration>, minimumDeadline: KProperty0<Duration>) {
    val duration = drain.get()
    val isDrainFitting = duration.isPositive() && duration <= ServerBuilder.MAX_DRAIN_TIMEOUT
    if (!isDrainFitting) fail(drain, DRAIN_MESSAGE, ViolationCodes.INVALID_DURATION)
    val isMinimumFitting = minimumDeadline.get() in Duration.ZERO..ServerBuilder.MAX_MINIMUM_DEADLINE
    if (!isMinimumFitting) fail(minimumDeadline, MINIMUM_MESSAGE, ViolationCodes.INVALID_DURATION)
}

internal fun ValidationScope.checkArrival(
    handshakes: KProperty0<Int>,
    headers: KProperty0<Duration>,
    body: KProperty0<Duration>,
) {
    if (handshakes.get() !in ServerBuilder.MIN_HANDSHAKES..ServerBuilder.MAX_HANDSHAKES) {
        fail(handshakes, "must be from 2 to 65536", ViolationCodes.INVALID_HANDSHAKES)
    }
    if (headers.get() !in shortestTimeout..ServerBuilder.MAX_HEADERS_TIMEOUT) {
        fail(headers, "must be from 1 ms to five minutes", ViolationCodes.INVALID_DURATION)
    }
    if (body.get() !in shortestTimeout..ServerBuilder.MAX_BODY_TIMEOUT) {
        fail(body, "must be from 1 ms to one hour", ViolationCodes.INVALID_DURATION)
    }
}
