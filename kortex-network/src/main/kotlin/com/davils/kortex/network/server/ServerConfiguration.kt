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

package com.davils.kortex.network.server

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The listeners of a service, as [ServerBuilder] describes them.
 *
 * Immutable and thread-safe.
 *
 * @property http the public listener, or null.
 * @property ipc the IPC listener, or null.
 * @property mesh the mesh listener, or null.
 * @property bootstrap the bootstrap listener, or null.
 * @property drainTimeout how long calls may finish once the shutdown drains.
 * @property minimumDeadline the least of its deadline a call must have left when it arrives.
 * @property maxHandshakes how many TLS handshakes a listener runs at once.
 * @property headersTimeout how long a connection may take to the complete headers of its first call.
 * @property bodyTimeout how long a call waits for more of its body.
 * @since 1.0.0
 */
public class ServerConfiguration internal constructor(
    public val http: HttpListener?,
    public val ipc: IpcListener?,
    public val mesh: MeshListener?,
    public val bootstrap: BootstrapListener?,
    public val drainTimeout: Duration,
    public val minimumDeadline: Duration,
    public val maxHandshakes: Int,
    public val headersTimeout: Duration,
    public val bodyTimeout: Duration,
    private val isListenerDeclared: Boolean,
) : Validatable {
    override fun ValidationScope.validate() {
        if (!isListenerDeclared) fail("declares no listener", ViolationCodes.NO_LISTENER)
        val isDrainValid = drainTimeout.isPositive() && drainTimeout <= ServerBuilder.MAX_DRAIN_TIMEOUT
        if (!isDrainValid) {
            fail(::drainTimeout, "must be positive and at most five minutes", ViolationCodes.INVALID_DURATION)
        }
        val isMinimumValid = !minimumDeadline.isNegative() && minimumDeadline <= ServerBuilder.MAX_MINIMUM_DEADLINE
        if (!isMinimumValid) {
            fail(::minimumDeadline, "must be between zero and ten seconds", ViolationCodes.INVALID_DURATION)
        }
        validateArrival()
    }

    private fun ValidationScope.validateArrival() {
        if (maxHandshakes !in ServerBuilder.MIN_HANDSHAKES..ServerBuilder.MAX_HANDSHAKES) {
            fail(::maxHandshakes, "must be from 2 to 65536", ViolationCodes.INVALID_HANDSHAKES)
        }
        if (headersTimeout !in SHORTEST_TIMEOUT..ServerBuilder.MAX_HEADERS_TIMEOUT) {
            fail(::headersTimeout, "must be from 1 ms to five minutes", ViolationCodes.INVALID_DURATION)
        }
        if (bodyTimeout !in SHORTEST_TIMEOUT..ServerBuilder.MAX_BODY_TIMEOUT) {
            fail(::bodyTimeout, "must be from 1 ms to one hour", ViolationCodes.INVALID_DURATION)
        }
    }

    override fun toString(): String {
        val shownHttp: Any = http ?: NONE
        val shownIpc: Any = ipc ?: NONE
        return "ServerConfiguration(http=$shownHttp, ipc=$shownIpc)"
    }

    private companion object {
        private const val NONE: String = "none"
        private val SHORTEST_TIMEOUT: Duration = 1.milliseconds
    }
}
