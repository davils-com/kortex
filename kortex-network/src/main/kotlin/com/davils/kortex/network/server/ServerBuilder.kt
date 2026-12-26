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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.tls.TlsContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the listeners of a service and how they drain when it stops.
 *
 * ```
 * install(Server) {
 *     http {
 *         port = Port(8443)
 *         tls = serverContext
 *     }
 *     ipc { address = IpcAddress.Named(IpcName("orders")) }
 * }
 * ```
 *
 * At least one listener is required. Not thread-safe: a builder is filled by one caller and sealed by its evaluation,
 * after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class ServerBuilder internal constructor() : ValidatingBuilder<ServerConfiguration>() {
    private val http: MutableList<HttpListenerBuilder.() -> Unit> = mutableListOf()
    private val ipc: MutableList<IpcListenerBuilder.() -> Unit> = mutableListOf()
    private val mesh: MutableList<MeshListenerBuilder.() -> Unit> = mutableListOf()
    private val bootstrap: MutableList<BootstrapListenerBuilder.() -> Unit> = mutableListOf()

    override val subject: String get() = "server"

    /**
     * How long the listeners let calls that already arrived finish once the shutdown drains, before they stop; at
     * most [MAX_DRAIN_TIMEOUT]. New calls are refused with 503 from the moment the drain begins.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var drainTimeout: Duration = DEFAULT_DRAIN_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The least of its deadline a call must have left when it arrives on a listener that honours deadlines, between
     * zero and [MAX_MINIMUM_DEADLINE]; a call with less is answered with 504 and the header `kortex-rejection` before
     * any work, because it could not finish in time anyway.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var minimumDeadline: Duration = DEFAULT_MINIMUM_DEADLINE
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How many TLS handshakes a listener runs at once, from [MIN_HANDSHAKES] to [MAX_HANDSHAKES]; a connection past
     * them is closed. One source, an IPv4 address or an IPv6 network of 64 bits, gets at most half of them. A
     * connection counts once its complete ClientHello arrived, for which it has three seconds. A service behind a
     * proxy that hides the addresses of its callers sets twice as many as it wants to run.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var maxHandshakes: Int = DEFAULT_MAX_HANDSHAKES
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a connection may take from its TLS handshake, or from being accepted without TLS, to the complete
     * headers of its first call; at most [MAX_HEADERS_TIMEOUT]. The connection is closed then. The IPC listener has the
     * limit of Konnect for the headers of every call.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var headersTimeout: Duration = DEFAULT_HEADERS_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a call waits for more of its body on every listener; at most [MAX_BODY_TIMEOUT]. Only the time the
     * operation spends waiting counts, and it starts anew with every kibibyte that arrives. The call is cancelled then,
     * answered with 408 unless its answer has begun, and gives its place in the admission back. An operation whose
     * callers send a body with longer pauses needs a longer timeout. On the IPC listener the timeout also bounds the
     * whole body.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var bodyTimeout: Duration = DEFAULT_BODY_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The TLS context of a mesh listener whose description names none, such as that of the credentials of the agent
     * or of the authority; `null` by default. It is what a configured mesh listener without key material takes, so
     * that the certificate can be renewed in place.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var meshTls: TlsContext? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The TLS context of a bootstrap listener whose description names none, such as that of the credentials of the
     * authority; `null` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var bootstrapTls: TlsContext? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Describes the public listener; at most once.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun http(block: HttpListenerBuilder.() -> Unit) {
        checkOpen()
        http += block
    }

    /**
     * Describes the mesh listener, with mutual TLS; at most once.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun mesh(block: MeshListenerBuilder.() -> Unit) {
        checkOpen()
        mesh += block
    }

    /**
     * Describes the IPC listener; at most once.
     *
     * @param block the description.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun ipc(block: IpcListenerBuilder.() -> Unit) {
        checkOpen()
        ipc += block
    }

    /**
     * Describes the bootstrap listener, over TLS without client certificates, on which services enroll with the
     * authority; at most once.
     *
     * @param block the listener.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun bootstrap(block: BootstrapListenerBuilder.() -> Unit) {
        checkOpen()
        bootstrap += block
    }

    override fun assemble(): ServerConfiguration {
        val publicListeners = http.map { block -> nested(HttpListenerBuilder(), ServerConfiguration::http, block) }
        val ipcListeners = ipc.map { block -> nested(IpcListenerBuilder(), ServerConfiguration::ipc, block) }
        val meshListeners = mesh.map { block -> nested(MeshListenerBuilder(meshTls), ServerConfiguration::mesh, block) }
        val bootstrapListeners = bootstrap.map { block ->
            nested(BootstrapListenerBuilder(bootstrapTls), ServerConfiguration::bootstrap, block)
        }
        return ServerConfiguration(
            http = publicListeners.firstOrNull(),
            ipc = ipcListeners.firstOrNull(),
            mesh = meshListeners.firstOrNull(),
            bootstrap = bootstrapListeners.firstOrNull(),
            drainTimeout = drainTimeout,
            minimumDeadline = minimumDeadline,
            maxHandshakes = maxHandshakes,
            headersTimeout = headersTimeout,
            bodyTimeout = bodyTimeout,
            isListenerDeclared = listOf(http, ipc, mesh, bootstrap).any { declared -> declared.isNotEmpty() },
        )
    }

    /**
     * The defaults and limits of a server.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The drain timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_DRAIN_TIMEOUT: Duration = 10.seconds

        /**
         * The longest drain timeout.
         *
         * @since 1.0.0
         */
        public val MAX_DRAIN_TIMEOUT: Duration = 300.seconds

        /**
         * The least deadline a call must have left unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_MINIMUM_DEADLINE: Duration = 5.milliseconds

        /**
         * The longest least deadline.
         *
         * @since 1.0.0
         */
        public val MAX_MINIMUM_DEADLINE: Duration = 10.seconds

        /**
         * The most handshakes at once unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAX_HANDSHAKES: Int = 256

        /**
         * The least number of handshakes at once.
         *
         * @since 1.0.0
         */
        public const val MIN_HANDSHAKES: Int = 2

        /**
         * The largest number of handshakes at once.
         *
         * @since 1.0.0
         */
        public const val MAX_HANDSHAKES: Int = 65_536

        /**
         * The headers timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_HEADERS_TIMEOUT: Duration = 10.seconds

        /**
         * The longest headers timeout.
         *
         * @since 1.0.0
         */
        public val MAX_HEADERS_TIMEOUT: Duration = 300.seconds

        /**
         * The body timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_BODY_TIMEOUT: Duration = 30.seconds

        /**
         * The longest body timeout.
         *
         * @since 1.0.0
         */
        public val MAX_BODY_TIMEOUT: Duration = 3_600.seconds
    }
}
