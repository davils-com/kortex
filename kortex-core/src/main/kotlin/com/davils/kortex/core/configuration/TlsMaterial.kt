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
 * The trust store of the JDK is never part of the trust: only the [anchors] named here are trusted. A context built
 * from this material can be rotated in place when the material changes.
 *
 * Immutable and thread-safe.
 *
 * @property identity the identity the endpoint presents, or `null` for none.
 * @param anchorNames the names of the certificates of the anchors the endpoint trusts, written as `anchors`.
 * @property serverName the name the peer must present, or `null` for the host name of its address.
 * @property isHostnameVerified whether the name of the peer is checked; `true` by default.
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
) {
    /**
     * The names of the certificates of the anchors the endpoint trusts.
     *
     * @since 1.0.0
     */
    @Transient
    public val anchors: List<String> = anchorNames.immutableList()

    private val facts: List<Any?> get() = listOf(identity, anchorNames, serverName, isHostnameVerified)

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
        val shownAnchors = anchors.joinToString(prefix = "[", postfix = "]") { name -> SafeText.quoted(name) }
        val shownServer = shown(serverName)
        return "TlsMaterial(identity=${identity ?: "none"}, anchors=$shownAnchors, serverName=$shownServer, " +
            "isHostnameVerified=$isHostnameVerified)"
    }

    private fun shown(name: String?): String {
        if (name == null) return "none"
        return SafeText.quoted(name)
    }
}
