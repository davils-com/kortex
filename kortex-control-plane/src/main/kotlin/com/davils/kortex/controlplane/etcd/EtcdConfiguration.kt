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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.controlplane.etcd

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.krypt.tls.TlsContext
import com.davils.krypt.tls.TlsRole
import com.davils.kvant.core.config.ClientConfigurationBuilder
import com.davils.kvant.core.security.Authentication

/**
 * How a service reaches etcd, as [EtcdBuilder] describes it.
 *
 * Immutable and thread-safe. Its `toString` names neither the user nor the password.
 *
 * @param client the description of the client with the DSL of kvant.
 * @param isDescribedTwice whether the client was described more than once.
 * @param tlsContext the TLS context through which etcd is reached.
 * @param authentication how the service authenticates.
 * @property isConnectedOnStart whether the start reaches etcd once.
 * @property probe the key the start reads.
 * @property indicator the name of the health indicator.
 * @property impact how far etcd pulls readiness down.
 * @param connector opens the client.
 * @since 1.0.0
 */
public class EtcdConfiguration internal constructor(
    private val client: (ClientConfigurationBuilder.() -> Unit)?,
    private val isDescribedTwice: Boolean,
    private val tlsContext: TlsContext?,
    internal val authentication: Authentication,
    public val isConnectedOnStart: Boolean,
    public val probe: String,
    public val indicator: String,
    public val impact: Impact,
    @property:DavilsInternal internal val connector: EtcdConnector,
) : Validatable {
    internal val description: ClientConfigurationBuilder.() -> Unit
        get() = checkNotNull(client) { VALID_ONLY }

    internal val tls: TlsContext
        get() = checkNotNull(tlsContext) { VALID_ONLY }

    override fun ValidationScope.validate() {
        if (client == null) fail(::client, "is required", ViolationCodes.MISSING_CLIENT)
        if (isDescribedTwice) fail(::client, "is described more than once", ViolationCode.DUPLICATE)
        checkTls()
        if (probe.isEmpty()) fail(::probe, "must not be empty", ViolationCodes.INVALID_PROBE)
        if (names.matches(indicator)) return
        fail(::indicator, NAME_MESSAGE, ViolationCodes.INVALID_NAME)
    }

    override fun toString(): String =
        "EtcdConfiguration(authentication=${kindOf(authentication)}, indicator=$indicator, impact=$impact)"

    private fun kindOf(authentication: Authentication): String {
        val isPassword = authentication is Authentication.Password
        return BY_USER.takeIf { isPassword } ?: BY_CERTIFICATE
    }

    private fun ValidationScope.checkTls() {
        val context = tlsContext
        if (context == null) {
            fail(::tlsContext, "is required, etcd is reached only over TLS", ViolationCodes.TLS_REQUIRED)
            return
        }
        val configuration = context.configuration
        val isPeerVerified = configuration.isHostnameVerified || configuration.authorizer != null
        val isIdentityNeeded = authentication is Authentication.Certificate
        val isHostnameNeeded = authentication is Authentication.Password
        if (configuration.role != TlsRole.Client) fail(::tlsContext, ROLE_MESSAGE, ViolationCodes.TLS_MISMATCH)
        if (configuration.trust.isSystemIncluded) fail(::tlsContext, TRUST_MESSAGE, ViolationCodes.TLS_MISMATCH)
        if (!isPeerVerified) fail(::tlsContext, PEER_MESSAGE, ViolationCodes.TLS_MISMATCH)
        if (H2 !in configuration.applicationProtocols) fail(::tlsContext, H2_MESSAGE, ViolationCodes.TLS_MISMATCH)
        if (isIdentityNeeded && configuration.identities.isEmpty()) {
            fail(::tlsContext, IDENTITY_MESSAGE, ViolationCodes.TLS_MISMATCH)
        }
        if (isHostnameNeeded && !configuration.isHostnameVerified) {
            fail(::tlsContext, HOSTNAME_MESSAGE, ViolationCodes.TLS_MISMATCH)
        }
    }

    private companion object {
        private const val H2: String = "h2"
        private const val BY_USER: String = "Password"
        private const val BY_CERTIFICATE: String = "Certificate"
        private const val VALID_ONLY: String = "Only a valid configuration is handed out"
        private const val NAME_MESSAGE: String = "must be a lower-case letter, then lower-case letters, digits and _"
        private const val ROLE_MESSAGE: String = "must be a context of the client role"
        private const val TRUST_MESSAGE: String =
            "must not trust the trust store of the JDK, which is read from the file system"
        private const val PEER_MESSAGE: String = "must verify the host names of the members or authorize them"
        private const val H2_MESSAGE: String = "must offer the application protocol h2, which gRPC needs"
        private const val IDENTITY_MESSAGE: String = "needs the identity whose certificate authenticates the service"
        private const val HOSTNAME_MESSAGE: String = "must verify host names when a password is sent"
        private val names: Regex = Regex("[a-z][a-z0-9_]{0,62}")
    }
}
