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

import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.core.configuration.TlsMaterial
import com.davils.kvant.core.endpoint.Endpoint
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

private const val HOSTNAME_MESSAGE: String = "must verify the host names of the members"
private const val IDENTITY_MESSAGE: String =
    "needs an identity whose certificate authenticates the service, or a password"

/**
 * The section `etcd` of the configuration of a service: the members, the key material, the authentication and the
 * timeouts of its client of etcd, turned into the configuration of [Etcd] by [EtcdSection].
 *
 * ```yaml
 * etcd:
 *   endpoints: [https://etcd-0.internal:2379, https://etcd-1.internal:2379, https://etcd-2.internal:2379]
 *   tls:
 *     identity:
 *       certificates: etcd/client.pem
 *       key: etcd/client.key
 *     anchors: [etcd/ca.pem]
 *   timeouts:
 *     call: 5s
 *     attempt: 1s
 * ```
 *
 * The service authenticates by the certificate of its identity unless [user] and [password] are set; a password is a
 * [Secret], written as a reference such as `${file:etcd/password}` and never as a value in production.
 *
 * Immutable and thread-safe.
 *
 * @param endpointUrls the members, written as `endpoints`.
 * @property tls the key material of the connection; the trust store of the JDK is never trusted.
 * @property user the user etcd knows the service by, or `null` to authenticate by the certificate.
 * @property password the password of [user], or `null`.
 * @property timeouts the timeouts of the client.
 * @property isConnectedOnStart whether the start reaches etcd, written as `connectOnStart`; `true` by default.
 * @since 1.0.0
 */
@Serializable
public class EtcdModel(
    @SerialName("endpoints")
    private val endpointUrls: List<String> = emptyList(),
    public val tls: TlsMaterial = TlsMaterial(),
    public val user: String? = null,
    public val password: Secret? = null,
    public val timeouts: EtcdTimeouts = EtcdTimeouts(),
    @SerialName("connectOnStart")
    public val isConnectedOnStart: Boolean = true,
) : Validatable {
    /**
     * The members, such as `https://etcd-0.internal:2379`.
     *
     * @since 1.0.0
     */
    @Transient
    public val endpoints: List<String> = endpointUrls.immutableList()

    private val facts: List<Any?> get() = listOf(endpointUrls, tls, user, password, timeouts, isConnectedOnStart)

    /**
     * Requires at least one member, every member as an `https` URL, verified host names, a user for a password, an
     * identity without one, and timeouts in range.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        if (endpoints.isEmpty()) fail(::endpoints, "must name at least one member", ViolationCodes.MISSING_ENDPOINTS)
        val isSecure = endpoints.all { url -> Endpoint.parseOrNull(url)?.isSecure == true }
        if (!isSecure) fail(::endpoints, "must name members by their https URLs", ViolationCodes.INVALID_ENDPOINT)
        if (!tls.isHostnameVerified) fail(::tls, HOSTNAME_MESSAGE, ViolationCodes.TLS_MISMATCH)
        val isIdentified = tls.identity != null || password != null
        if (!isIdentified) fail(::tls, IDENTITY_MESSAGE, ViolationCodes.TLS_MISMATCH)
        within(::timeouts) { with(timeouts) { validate() } }
        if (password != null && user == null) fail(::user, "must be set with a password", ViolationCodes.MISSING_USER)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is EtcdModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section, escaped, and never the password.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownEndpoints = endpoints.joinToString(prefix = "[", postfix = "]") { url -> SafeText.quoted(url) }
        val authentication = "Password".takeIf { password != null } ?: "Certificate"
        return "EtcdModel(endpoints=$shownEndpoints, authentication=$authentication, timeouts=$timeouts, " +
            "isConnectedOnStart=$isConnectedOnStart)"
    }
}
