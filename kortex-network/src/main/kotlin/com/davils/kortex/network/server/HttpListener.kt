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
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import kotlin.time.Duration

/**
 * The public listener of a service, as [HttpListenerBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property host the address it listens on.
 * @property port the port it listens on; 0 for one the system chooses.
 * @property tls the TLS context, or null when TLS is off.
 * @property isTlsDisabled whether it speaks plain text.
 * @property handshakeTimeout how long a client may take to complete the TLS handshake.
 * @property admission the admission of the listener.
 * @since 1.0.0
 */
public class HttpListener internal constructor(
    public val host: String,
    public val port: Port,
    public val tls: TlsContext?,
    public val isTlsDisabled: Boolean,
    public val handshakeTimeout: Duration,
    public val admission: Admission,
) : Validatable {
    override fun ValidationScope.validate() {
        if (host.isBlank()) fail(::host, "must name an address", ViolationCodes.INVALID_ADDRESS)
        val limits = HttpListenerBuilder.MIN_HANDSHAKE_TIMEOUT..HttpListenerBuilder.MAX_HANDSHAKE_TIMEOUT
        val isTimeoutValid = handshakeTimeout in limits
        if (!isTimeoutValid) fail(::handshakeTimeout, TIMEOUT_MESSAGE, ViolationCodes.INVALID_DURATION)
        if (isTlsDisabled) checkDisabled()
        if (!isTlsDisabled) checkEnabled()
    }

    override fun toString(): String = "HttpListener($host:${port.value}, tls=${!isTlsDisabled})"

    private fun ValidationScope.checkDisabled() {
        if (tls != null) fail(::tls, "must not be set while TLS is off", ViolationCodes.TLS_MISMATCH)
        warn(::isTlsDisabled, "lets every connection travel in plain text", ViolationCodes.TLS_DISABLED)
    }

    private fun ValidationScope.checkEnabled() {
        val context = tls ?: return fail(::tls, "is required while TLS is on", ViolationCodes.TLS_REQUIRED)
        val configuration = context.configuration
        val isServer = configuration.role == TlsRole.Server
        if (!isServer) fail(::tls, "must be a context of the server role", ViolationCodes.TLS_MISMATCH)
        if (configuration.trust.isSystemIncluded) fail(::tls, SYSTEM_TRUST_MESSAGE, ViolationCodes.TLS_MISMATCH)
    }

    private companion object {
        private const val TIMEOUT_MESSAGE: String = "must be at least a millisecond and at most a minute"
        private const val SYSTEM_TRUST_MESSAGE: String =
            "must not trust the trust store of the JDK, which is read from the file system"
    }
}
