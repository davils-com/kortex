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

package com.davils.kortex.configuration

import com.davils.knot.configuration.core.secret.Secret
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import kotlinx.serialization.Serializable

/**
 * Where the identity of a TLS endpoint lies: a certificate chain and its private key in PEM, named by the
 * [MaterialSource][com.davils.krypt.keystore.material.MaterialSource] of the application.
 *
 * ```yaml
 * identity:
 *   certificates: etcd/client.pem
 *   key: etcd/client.key
 *   password: ${file:etcd/client.pass}
 * ```
 *
 * The names are handed to the source as they are written; Kortex never opens a file. A password is a [Secret] and is
 * only accepted as a reference of a secret resolver in production.
 *
 * Immutable and thread-safe.
 *
 * @property certificates the name of the certificate chain, from the certificate of the key to its issuers.
 * @property key the name of the private key, the same as [certificates] when both lie in one text.
 * @property password the password of an encrypted key, or `null` for an unencrypted one.
 * @since 1.0.0
 */
@Serializable
public class IdentityMaterial(
    public val certificates: String,
    public val key: String = certificates,
    public val password: Secret? = null,
) {
    private val facts: List<Any?> get() = listOf(certificates, key, password)

    /**
     * Compares the names and the password.
     *
     * @param other the other object.
     * @return `true` if [other] names the same material.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is IdentityMaterial && facts == other.facts

    /**
     * Hashes the names and the password.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the names, escaped, and never the password.
     *
     * @return the material as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownPassword = SafeText.REDACTED.takeIf { password != null } ?: "none"
        return "IdentityMaterial(certificates=${SafeText.quoted(certificates)}, key=${SafeText.quoted(key)}, " +
            "password=$shownPassword)"
    }
}
