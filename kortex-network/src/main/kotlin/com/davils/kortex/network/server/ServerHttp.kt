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

package com.davils.kortex.network.server

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.TlsMaterial
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

private const val HTTP_PORT: Int = 8443
private const val MAX_PORT: Int = 65_535

/**
 * The public listener of the section `server`, for callers outside the mesh.
 *
 * ```yaml
 * http:
 *   port: 8443
 *   tls:
 *     identity:
 *       certificates: server/public.pem
 *       key: server/public.key
 * ```
 *
 * TLS is on with the identity of [tls]; [isPlaintext] turns it off and is meant for local development only.
 *
 * Immutable and thread-safe.
 *
 * @property host the address to listen on.
 * @property port the port to listen on, 8443 by default.
 * @property tls the key material of the listener.
 * @property isPlaintext whether TLS is off, written as `plaintext`; `false` by default.
 * @property handshakeTimeout how long a client may take for the TLS handshake.
 * @property admission the admission of the listener, or `null` for the defaults of its kind.
 * @since 1.0.0
 */
@Serializable
public class ServerHttp(
    public val host: String = HttpListenerBuilder.DEFAULT_HOST,
    public val port: Int = HTTP_PORT,
    public val tls: TlsMaterial = TlsMaterial(),
    @SerialName("plaintext")
    public val isPlaintext: Boolean = false,
    @Serializable(with = DurationText::class)
    public val handshakeTimeout: Duration = HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT,
    public val admission: ServerAdmission? = null,
) : Validatable {
    private val facts: List<Any?> get() = listOf(host, port, tls, isPlaintext, handshakeTimeout, admission)

    /**
     * Requires an address and a port.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val admitting = admission
        if (admitting != null) within(::admission) { with(admitting) { validate() } }
        if (host.isBlank()) fail(::host, "must name an address", ViolationCodes.INVALID_ADDRESS)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ServerHttp && facts == other.facts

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
        "ServerHttp(host=${SafeText.quoted(host)}, port=$port, tls=$tls, isPlaintext=$isPlaintext, " +
            "handshakeTimeout=$handshakeTimeout, admission=${admission ?: "default"})"
}
