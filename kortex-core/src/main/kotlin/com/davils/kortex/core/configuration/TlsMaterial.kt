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

package com.davils.kortex.core.configuration

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.collection.immutableMap
import com.davils.kore.core.text.SafeText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * The key material of a TLS endpoint: its own identity, the anchors it trusts and how it checks the name of its peer.
 *
 * ```yaml
 * tls:
 *   identity:
 *     certificates: etcd/client.pem
 *     key: etcd/client.key
 *   anchors: [etcd/ca.pem]
 *   serverName: etcd.internal
 * ```
 *
 * The trust store of the JDK is never part of the trust: only the [anchors] and [domainAnchors] named here are
 * trusted. A context built from this material can be rotated in place when the material changes.
 *
 * An endpoint of the mesh that trusts several trust domains with authorities of their own names the anchors of each,
 * so that the authority of one can never vouch for a service of another:
 *
 * ```yaml
 * tls:
 *   identity: { certificates: mesh/svid.pem, key: mesh/svid.key }
 *   anchors: [prod-ca.pem]
 *   domainAnchors:
 *     partner.example: [partner-ca.pem, partner-ca-next.pem]
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property identity the identity the endpoint presents, or `null` for none.
 * @param anchorNames the names of the certificates of the anchors the endpoint trusts, written as `anchors`.
 * @property serverName the name the peer must present, or `null` for the host name of its address.
 * @property isHostnameVerified whether the name of the peer is checked; `true` by default.
 * @param domainAnchorNames the names of the certificates of the anchors by the trust domain they vouch for, written
 *   as `domainAnchors`.
 * @since 1.0.0
 */
@Serializable
public class TlsMaterial(
    public val identity: IdentityMaterial? = null,
    @SerialName("anchors")
    private val anchorNames: List<String> = emptyList(),
    public val serverName: String? = null,
    @SerialName("verifyHostnames")
    public val isHostnameVerified: Boolean = true,
    @SerialName("domainAnchors")
    private val domainAnchorNames: Map<String, List<String>> = emptyMap(),
) {
    /**
     * The names of the certificates of the anchors the endpoint trusts.
     *
     * @since 1.0.0
     */
    @Transient
    public val anchors: List<String> = anchorNames.immutableList()

    /**
     * The names of the certificates of the anchors by the trust domain they vouch for, such as `partner.example`; the
     * trust domains of the mesh that are not named here are vouched for by [anchors]. Only the endpoints of the mesh
     * know trust domains, so every other one refuses it.
     *
     * @since 1.0.0
     */
    @Transient
    public val domainAnchors: Map<String, List<String>> =
        domainAnchorNames.mapValues { (_, names) -> names.immutableList() }.immutableMap()

    private val facts: List<Any?>
        get() = listOf(identity, anchorNames, serverName, isHostnameVerified, domainAnchorNames)

    /**
     * Compares the material.
     *
     * @param other the other object.
     * @return `true` if [other] is the same material.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is TlsMaterial && facts == other.facts

    /**
     * Hashes the material.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the material, never a password.
     *
     * @return the material as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownServer = shown(serverName)
        val shownDomains = domainAnchors.entries.joinToString(prefix = "{", postfix = "}") { (domain, names) ->
            "${SafeText.quoted(domain)}=${shown(names)}"
        }
        return "TlsMaterial(identity=${identity ?: "none"}, anchors=${shown(anchors)}, serverName=$shownServer, " +
            "isHostnameVerified=$isHostnameVerified, domainAnchors=$shownDomains)"
    }

    private fun shown(names: List<String>): String =
        names.joinToString(prefix = "[", postfix = "]") { name -> SafeText.quoted(name) }

    private fun shown(name: String?): String {
        if (name == null) return "none"
        return SafeText.quoted(name)
    }
}
