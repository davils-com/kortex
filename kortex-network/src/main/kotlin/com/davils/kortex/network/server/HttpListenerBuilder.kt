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

import com.davils.konnect.core.port.Port
import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.krypt.tls.TlsContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Describes the public listener of a service: where it listens and the TLS it terminates.
 *
 * TLS is on by default and needs a [TlsContext] of krypt in the server role; the context decides the versions, the
 * identities, ALPN and whether clients must present certificates. Switching TLS off is an explicit opt-in for a
 * service behind a proxy that terminates TLS itself, and is reported as a warning.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class HttpListenerBuilder internal constructor() : ValidatingBuilder<HttpListener>() {
    override val subject: String get() = "http"

    /**
     * The address to listen on, a host name or an IP address; every address of the host by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var host: String = DEFAULT_HOST
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The port to listen on; [DEFAULT_PORT] by default. Port 0 lets the system choose a free port, which
     * [Listeners.httpPort] tells once the service started.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var port: Port = DEFAULT_PORT
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The TLS context of krypt every connection is terminated with; required unless [isTlsDisabled].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tls: TlsContext? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the listener speaks plain text; false by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isTlsDisabled: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a client may take to complete the TLS handshake; between [MIN_HANDSHAKE_TIMEOUT] and
     * [MAX_HANDSHAKE_TIMEOUT].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var handshakeTimeout: Duration = DEFAULT_HANDSHAKE_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    private var admission: Admission? = null

    /**
     * Configures the admission of the listener.
     *
     * @param block the configuration, starting at the defaults of a public listener.
     * @since 1.0.0
     */
    public fun admission(block: AdmissionBuilder.() -> Unit) {
        admission = nested(AdmissionBuilder(Admission.PUBLIC), ::admission, block)
    }

    override fun assemble(): HttpListener = HttpListener(
        host = host,
        port = port,
        tls = tls,
        isTlsDisabled = isTlsDisabled,
        handshakeTimeout = handshakeTimeout,
        admission = admission ?: Admission.PUBLIC,
    )

    /**
     * The defaults of the public listener.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The host unless another one is set: every address of the host.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_HOST: String = "0.0.0.0"

        /**
         * The port unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_PORT: Port = Port(8443)

        /**
         * The handshake timeout unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_HANDSHAKE_TIMEOUT: Duration = 10.seconds

        /**
         * The shortest handshake timeout.
         *
         * @since 1.0.0
         */
        public val MIN_HANDSHAKE_TIMEOUT: Duration = 1.milliseconds

        /**
         * The longest handshake timeout.
         *
         * @since 1.0.0
         */
        public val MAX_HANDSHAKE_TIMEOUT: Duration = 60.seconds
    }
}
