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
import com.davils.kortex.network.server.internal.checkHandshakeTimeout
import kotlinx.serialization.Serializable
import kotlin.time.Duration

private const val BOOTSTRAP_PORT: Int = 9444
private const val MAX_PORT: Int = 65_535
private const val UNUSED_MESSAGE: String = "must be empty, the listener asks for no client certificate"

/**
 * The bootstrap listener of the section `server`, over which services without a certificate enroll with the authority.
 *
 * ```yaml
 * bootstrap:
 *   port: 9444
 *   tls:
 *     identity:
 *       certificates: authority/bootstrap.pem
 *       key: authority/bootstrap.key
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property host the address to listen on.
 * @property port the port to listen on, 9444 by default.
 * @property tls the key material of the listener, or `null` for the context of the code; callers present no
 *   certificate, so it names no anchors.
 * @property handshakeTimeout how long a caller may take for the TLS handshake.
 * @since 1.0.0
 */
@Serializable
public class ServerBootstrap(
    public val host: String = HttpListenerBuilder.DEFAULT_HOST,
    public val port: Int = BOOTSTRAP_PORT,
    public val tls: TlsMaterial? = null,
    @Serializable(with = DurationText::class)
    public val handshakeTimeout: Duration = HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT,
) : Validatable {
    private val facts: List<Any?> get() = listOf(host, port, tls, handshakeTimeout)

    /**
     * Requires an address, a port and a time limit in range, and no anchors, because callers present no certificate.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        checkHandshakeTimeout(::handshakeTimeout)
        if (host.isBlank()) fail(::host, "must name an address", ViolationCodes.INVALID_ADDRESS)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
        val material = tls
        if (material != null) within(::tls) { checkAnchors(material) }
    }

    private fun ValidationScope.checkAnchors(material: TlsMaterial) {
        val isUnused = material.anchors.isNotEmpty()
        if (isUnused) fail(material::anchors, UNUSED_MESSAGE, ViolationCodes.WITHOUT_EFFECT)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ServerBootstrap && facts == other.facts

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
    override fun toString(): String {
        val shownTls: Any = tls ?: "none"
        return "ServerBootstrap(host=${SafeText.quoted(host)}, port=$port, tls=$shownTls, " +
            "handshakeTimeout=$handshakeTimeout)"
    }
}
