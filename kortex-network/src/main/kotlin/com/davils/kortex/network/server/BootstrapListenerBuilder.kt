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

/**
 * Describes the bootstrap listener of a service: where a service that has no certificate yet enrolls with the
 * authority of the mesh, always over TLS.
 *
 * The [TlsContext] of krypt must be of the server role and must not ask for client certificates, because an
 * enrolling service has none; the operations served here authenticate their callers themselves, such as with a
 * single-use join token. Only APIs that declare [Exposure.Bootstrap] are served. Plain text is never possible.
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @param shared the context unless [tls] names another.
 * @since 1.0.0
 */
@DavilsDsl
public class BootstrapListenerBuilder internal constructor(
    shared: TlsContext? = null,
) : ValidatingBuilder<BootstrapListener>() {
    override val subject: String get() = "bootstrap"

    /**
     * The address to listen on; every address of the host by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var host: String = HttpListenerBuilder.DEFAULT_HOST
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The port to listen on; [DEFAULT_PORT] by default, 0 for one the system chooses.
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
     * The TLS context of krypt every connection is terminated with; required, unless
     * [ServerBuilder.bootstrapTls] names one.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tls: TlsContext? = shared
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How long a peer may take to complete the TLS handshake; between
     * [HttpListenerBuilder.MIN_HANDSHAKE_TIMEOUT] and [HttpListenerBuilder.MAX_HANDSHAKE_TIMEOUT].
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var handshakeTimeout: Duration = HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): BootstrapListener =
        BootstrapListener(host = host, port = port, tls = tls, handshakeTimeout = handshakeTimeout)

    /**
     * The defaults of the mesh listener.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The port unless another one is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_PORT: Port = Port(9444)
    }
}
