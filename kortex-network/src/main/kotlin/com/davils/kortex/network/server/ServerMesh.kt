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
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.DurationText
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kortex.core.configuration.isTrustDomain
import com.davils.kortex.network.server.internal.checkHandshakeTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlin.time.Duration

private const val MESH_PORT: Int = 9443
private const val MAX_PORT: Int = 65_535
private const val UNUSED_MESSAGE: String = "apply only to the key material of the section, which names none"

/**
 * The mesh listener of the section `server`, for the other services of the mesh over mutual TLS.
 *
 * ```yaml
 * mesh:
 *   port: 9443
 *   tls:
 *     identity:
 *       certificates: mesh/svid.pem
 *       key: mesh/svid.key
 *     anchors: [mesh/bundle.pem]
 *   trustDomains: [prod.example]
 * ```
 *
 * Every peer must present a certificate whose SPIFFE id lies in one of [trustDomains], anchored in the anchors [tls]
 * names for that trust domain; several trust domains with several authorities need `domainAnchors`.
 * Without [tls] the context comes from the code, such as the credentials of the agent, through [ServerBuilder.meshTls];
 * that context decides whom it trusts, so [trustDomains] are refused then.
 *
 * Immutable and thread-safe.
 *
 * @property host the address to listen on.
 * @property port the port to listen on, 9443 by default.
 * @property tls the key material of the listener, or `null` for the context of the code.
 * @param trustDomainNames the trust domains whose services may call, written as `trustDomains`.
 * @property handshakeTimeout how long a peer may take for the TLS handshake.
 * @property admission the admission of the listener, or `null` for the defaults of its kind.
 * @since 1.0.0
 */
@Serializable
public class ServerMesh(
    public val host: String = HttpListenerBuilder.DEFAULT_HOST,
    public val port: Int = MESH_PORT,
    public val tls: TlsMaterial? = null,
    @SerialName("trustDomains")
    private val trustDomainNames: List<String> = emptyList(),
    @Serializable(with = DurationText::class)
    public val handshakeTimeout: Duration = HttpListenerBuilder.DEFAULT_HANDSHAKE_TIMEOUT,
    public val admission: ServerAdmission? = null,
) : Validatable {
    /**
     * The trust domains whose services may call, such as `prod.example`.
     *
     * @since 1.0.0
     */
    @Transient
    public val trustDomains: List<String> = trustDomainNames.immutableList()

    private val facts: List<Any?> get() = listOf(host, port, tls, trustDomainNames, handshakeTimeout, admission)

    /**
     * Requires an address, a port, a time limit in range, limits of the admission in order, and trust domains with key
     * material and only with it.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val admitting = admission
        if (admitting != null) within(::admission) { with(admitting.over(Admission.MESH)) { validate() } }
        checkHandshakeTimeout(::handshakeTimeout)
        if (host.isBlank()) fail(::host, "must name an address", ViolationCodes.INVALID_ADDRESS)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
        val isTrusting = tls == null || trustDomains.isNotEmpty()
        if (!isTrusting) fail(::trustDomains, "must name a trust domain", ViolationCodes.MISSING_TRUST_DOMAIN)
        val isEffective = tls != null || trustDomains.isEmpty()
        if (!isEffective) fail(::trustDomains, UNUSED_MESSAGE, ViolationCodes.WITHOUT_EFFECT)
        val isNamed = trustDomains.all(::isTrustDomain)
        if (!isNamed) fail(::trustDomains, "must name trust domains", ViolationCodes.INVALID_TRUST_DOMAIN)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is ServerMesh && facts == other.facts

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
        val shownDomains = trustDomains.joinToString(prefix = "[", postfix = "]") { name -> SafeText.quoted(name) }
        val material = listOfNotNull(tls).joinToString()
        val shownTls = material.ifEmpty { "code" }
        return "ServerMesh(host=${SafeText.quoted(host)}, port=$port, tls=$shownTls, trustDomains=$shownDomains, " +
            "handshakeTimeout=$handshakeTimeout, admission=${admission ?: "default"})"
    }
}
