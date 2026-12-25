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
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.network.server.internal.checkArrival
import com.davils.kortex.network.server.internal.checkDraining
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The section `server` of the configuration of a service: its listeners, turned into the configuration of [Server] by
 * [serverSection]. A listener that the section leaves out is not bound.
 *
 * ```yaml
 * server:
 *   mesh:
 *     port: 9443
 *   ipc:
 *     name: orders
 *   drainTimeout: 20s
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property http the public listener, or `null` for none.
 * @property mesh the mesh listener, or `null` for none.
 * @property ipc the IPC listener, or `null` for none.
 * @property bootstrap the bootstrap listener, or `null` for none.
 * @property drainTimeout how long the shutdown lets calls in flight finish.
 * @property minimumDeadline the least of its deadline a call must have left when it arrives.
 * @property maxHandshakes how many TLS handshakes a listener runs at once.
 * @property headersTimeout how long a connection may take to the complete headers of its first call.
 * @property bodyTimeout how long a call waits for more of its body.
 * @since 1.0.0
 */
@Serializable
public class ServerModel(
    public val http: ServerHttp? = null,
    public val mesh: ServerMesh? = null,
    public val ipc: ServerIpc? = null,
    public val bootstrap: ServerBootstrap? = null,
    @Serializable(with = DurationText::class)
    public val drainTimeout: Duration = ServerBuilder.DEFAULT_DRAIN_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val minimumDeadline: Duration = ServerBuilder.DEFAULT_MINIMUM_DEADLINE,
    public val maxHandshakes: Int = ServerBuilder.DEFAULT_MAX_HANDSHAKES,
    @Serializable(with = DurationText::class)
    public val headersTimeout: Duration = ServerBuilder.DEFAULT_HEADERS_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val bodyTimeout: Duration = ServerBuilder.DEFAULT_BODY_TIMEOUT,
) : Validatable {
    private val limits: List<Duration> get() = listOf(drainTimeout, minimumDeadline, headersTimeout, bodyTimeout)
    private val facts: List<Any?> get() = listOf(http, mesh, ipc, bootstrap, limits, maxHandshakes)

    /**
     * Checks every listener the section declares.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        checkDraining(drain = ::drainTimeout, minimumDeadline = ::minimumDeadline)
        checkArrival(handshakes = ::maxHandshakes, headers = ::headersTimeout, body = ::bodyTimeout)
        val isListening = listOf(http, mesh, ipc, bootstrap).any { listener -> listener != null }
        if (!isListening) warn("declares no listener, so the code must", ViolationCodes.NO_LISTENER)
        val public = http
        if (public != null) within(::http) { with(public) { validate() } }
        val meshed = mesh
        if (meshed != null) within(::mesh) { with(meshed) { validate() } }
        val local = ipc
        if (local != null) within(::ipc) { with(local) { validate() } }
        val enrolling = bootstrap
        if (enrolling != null) within(::bootstrap) { with(enrolling) { validate() } }
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ServerModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ServerModel(http=${http ?: "none"}, mesh=${mesh ?: "none"}, ipc=${ipc ?: "none"}, " +
            "bootstrap=${bootstrap ?: "none"}, drainTimeout=$drainTimeout, minimumDeadline=$minimumDeadline, " +
            "maxHandshakes=$maxHandshakes, headersTimeout=$headersTimeout, bodyTimeout=$bodyTimeout)"
}
