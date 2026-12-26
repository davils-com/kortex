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
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.krypt.tls.ClientAuthentication
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import kotlin.time.Duration

/**
 * The bootstrap listener of a service, as [BootstrapListenerBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property host the address it listens on.
 * @property port the port it listens on; 0 for one the system chooses.
 * @property handshakeTimeout how long a peer may take to complete the TLS handshake.
 * @since 1.0.0
 */
public class BootstrapListener internal constructor(
    public val host: String,
    public val port: Port,
    private val tls: TlsContext?,
    public val handshakeTimeout: Duration,
) : Validatable {
    /**
     * The TLS context every connection is terminated with.
     *
     * @since 1.0.0
     */
    public val context: TlsContext
        get() = checkNotNull(tls) { "Only a valid listener is handed out" }

    override fun ValidationScope.validate() {
        if (host.isBlank()) fail(::host, "must name an address", ViolationCodes.INVALID_ADDRESS)
        val limits = HttpListenerBuilder.MIN_HANDSHAKE_TIMEOUT..HttpListenerBuilder.MAX_HANDSHAKE_TIMEOUT
        val isTimeoutValid = handshakeTimeout in limits
        if (!isTimeoutValid) fail(::handshakeTimeout, TIMEOUT_MESSAGE, ViolationCodes.INVALID_DURATION)
        val context = tls ?: return fail(::tls, "is required on the bootstrap listener", ViolationCodes.TLS_REQUIRED)
        checkAnonymous(context)
    }

    override fun toString(): String = "BootstrapListener($host:${port.value})"

    private fun ValidationScope.checkAnonymous(context: TlsContext) {
        val configuration = context.configuration
        val isServer = configuration.role == TlsRole.Server
        if (!isServer) fail(::tls, "must be a context of the server role", ViolationCodes.TLS_MISMATCH)
        val isAnonymous = configuration.clientAuthentication == ClientAuthentication.None
        if (!isAnonymous) fail(::tls, ANONYMOUS_MESSAGE, ViolationCodes.TLS_MISMATCH)
        if (configuration.trust.isSystemIncluded) fail(::tls, SYSTEM_TRUST_MESSAGE, ViolationCodes.TLS_MISMATCH)
    }

    private companion object {
        private const val TIMEOUT_MESSAGE: String = "must be at least a millisecond and at most a minute"
        private const val ANONYMOUS_MESSAGE: String =
            "must not ask for the certificate of a peer, which a service that enrolls does not have yet"
        private const val SYSTEM_TRUST_MESSAGE: String =
            "must not trust the trust store of the JDK, which is read from the file system"
    }
}
