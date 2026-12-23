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

package com.davils.kortex.network.enrollment

import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.isTrustDomain
import com.davils.kortex.network.internal.HostAddress
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

private const val DEFAULT_PORT: Int = 9444
private const val MAX_PORT: Int = 65_535

/**
 * The section `enrollment` of the configuration of a service: where the authority of its mesh is, what proves it and
 * the join token, turned into the description of an enrollment by [EnrollmentSection].
 *
 * ```yaml
 * enrollment:
 *   hosts: [control-plane-0.internal, control-plane-1.internal]
 *   trustDomain: prod.example
 *   anchors: [mesh/root.pem]
 *   token: ${file:mesh/token}
 * ```
 *
 * The token is a [Secret], written as a reference and never as a value in production. It works once, so a service that
 * starts again needs a new one below the same name.
 *
 * Immutable and thread-safe.
 *
 * @param hostNames the hosts of the bootstrap listeners of the authority, written as `hosts`.
 * @property port the port of every one that names none, 9444 by default.
 * @property service the name of the service of the authority, whose SPIFFE id its certificate must name.
 * @property trustDomain the trust domain of the mesh.
 * @param anchorNames the names of the certificates of the anchors, written as `anchors`.
 * @property token the join token, or `null`, which is refused.
 * @since 1.0.0
 */
@Serializable
public class EnrollmentModel(
    @SerialName("hosts")
    private val hostNames: List<String> = emptyList(),
    public val port: Int = DEFAULT_PORT,
    public val service: String = EnrollmentBuilder.DEFAULT_SERVICE,
    public val trustDomain: String = "",
    @SerialName("anchors")
    private val anchorNames: List<String> = emptyList(),
    public val token: Secret? = null,
) : Validatable {
    /**
     * The hosts of the bootstrap listeners of the authority, in the order they are asked.
     *
     * @since 1.0.0
     */
    @Transient
    public val hosts: List<String> = hostNames.immutableList()

    /**
     * The names of the certificates of the authorities the mesh trusts.
     *
     * @since 1.0.0
     */
    @Transient
    public val anchors: List<String> = anchorNames.immutableList()

    private val facts: List<Any?> get() = listOf(hostNames, port, service, trustDomain, anchorNames, token)

    /**
     * Requires the hosts, the port, the service and the trust domain of the authority, its anchors and a token.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        val isAddressed = hosts.isNotEmpty() && hosts.all { text -> HostAddress.parseOrNull(text) != null }
        if (!isAddressed) fail(::hosts, "must name the hosts of the authority", ViolationCodes.MISSING)
        val isBounded = hosts.size <= EnrollmentBuilder.MAX_HOSTS
        if (!isBounded) fail(::hosts, "must name fewer hosts", ViolationCodes.OUT_OF_RANGE)
        if (port !in 1..MAX_PORT) fail(::port, "must be a port from 1 to $MAX_PORT", ViolationCodes.INVALID_PORT)
        if (service.isBlank()) fail(::service, "must name the service of the authority", ViolationCodes.MISSING)
        if (!isTrustDomain(trustDomain)) {
            fail(::trustDomain, "must be a trust domain such as prod.example", ViolationCodes.INVALID_TRUST_DOMAIN)
        }
        if (anchors.isEmpty()) fail(::anchors, "must name the authorities to trust", ViolationCodes.MISSING)
        if (token == null) fail(::token, "must name the join token", ViolationCodes.MISSING)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is EnrollmentModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section, escaped, and never the token.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownHosts = hosts.joinToString(prefix = "[", postfix = "]") { name -> SafeText.quoted(name) }
        return "EnrollmentModel(hosts=$shownHosts, port=$port, service=${SafeText.quoted(service)}, " +
            "trustDomain=${SafeText.quoted(trustDomain)})"
    }
}
