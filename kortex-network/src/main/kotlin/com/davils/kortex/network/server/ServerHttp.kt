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
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

private const val HTTP_PORT: Int = 8443
private const val MAX_PORT: Int = 65_535
private const val PLAINTEXT_MESSAGE: String = "must not be set while TLS is off"
private const val UNUSED_MESSAGE: String = "keep nobody out unless requireClientCertificate is set"
private const val MISSING_MESSAGE: String = "must name who vouches for the client certificates"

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
 * TLS is on with the identity of [tls]; [isPlaintext] turns it off and is meant for local development only. Anyone who
 * reaches the port may call unless [isClientCertificateRequired] demands a certificate that leads to one of the anchors
 * of [tls]; anchors without it are refused, because they would keep nobody out.
 *
 * Immutable and thread-safe.
 *
 * @property host the address to listen on.
 * @property port the port to listen on, 8443 by default.
 * @property tls the key material of the listener.
 * @property isPlaintext whether TLS is off, written as `plaintext`; `false` by default.
 * @property handshakeTimeout how long a client may take for the TLS handshake.
 * @property admission the admission of the listener, or `null` for the defaults of its kind.
 * @property isClientCertificateRequired whether a client must present a certificate the anchors of [tls] vouch for,
 *   written as `requireClientCertificate`; `false` by default.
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
    @SerialName("requireClientCertificate")
    public val isClientCertificateRequired: Boolean = false,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(host, port, tls, isPlaintext, handshakeTimeout, admission, isClientCertificateRequired)

    /**
     * Requires an address, a port, a time limit in range, limits of the admission in order, and anchors with a required
     * client certificate and only with it.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val admitting = admission
        if (admitting != null) within(::admission) { with(admitting.over(Admission.PUBLIC)) { validate() } }
        checkHandshakeTimeout(::handshakeTimeout)
        if (host.isBlank()) fail(::host, "must name an address", ViolationCodes.INVALID_ADDRESS)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
        val isContradicting = isPlaintext && isClientCertificateRequired
        if (isContradicting) fail(::isClientCertificateRequired, PLAINTEXT_MESSAGE, ViolationCodes.TLS_MISMATCH)
        within(::tls) { checkAnchors(tls) }
    }

    private fun ValidationScope.checkAnchors(material: TlsMaterial) {
        val isTrusting = material.anchors.isNotEmpty()
        val isUnused = isTrusting && !isClientCertificateRequired
        val isMissing = !isTrusting && isClientCertificateRequired
        if (isUnused) fail(material::anchors, UNUSED_MESSAGE, ViolationCodes.WITHOUT_EFFECT)
        if (isMissing) fail(material::anchors, MISSING_MESSAGE, ViolationCodes.TLS_MISMATCH)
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
            "handshakeTimeout=$handshakeTimeout, admission=${admission ?: "default"}, " +
            "isClientCertificateRequired=$isClientCertificateRequired)"
}
