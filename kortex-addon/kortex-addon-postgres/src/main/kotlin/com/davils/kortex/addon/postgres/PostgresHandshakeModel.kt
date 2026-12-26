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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kostgres.core.tls.ChannelBinding
import com.davils.kostgres.core.tls.TlsNegotiation
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How the TLS handshake of a [PostgresModel] with the server goes beyond its material.
 *
 * Immutable and thread-safe.
 *
 * @property channelBinding whether the login with SCRAM is bound to the TLS session; `Require` refuses a server that
 * cannot.
 * @property negotiation whether TLS is asked for in the protocol of Postgres or starts at once, which needs PostgreSQL
 * 17.
 * @property isClassicAllowed whether the classical key exchange is offered after the hybrid post-quantum one; a server
 * without a hybrid group, such as one with OpenSSL before 3.5, needs it, and a recorded session can then be decrypted
 * by a quantum computer later.
 * @since 1.0.0
 */
@Serializable
public class PostgresHandshakeModel(
    public val channelBinding: ChannelBinding = ChannelBinding.Prefer,
    public val negotiation: TlsNegotiation = TlsNegotiation.Postgres,
    @SerialName("classicKeyExchange")
    public val isClassicAllowed: Boolean = false,
) : Validatable {
    private val facts: List<Any?> get() = listOf(channelBinding, negotiation, isClassicAllowed)

    /**
     * Requires every value of the handshake to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate(): Unit = Unit

    /**
     * Compares the handshake.
     *
     * @param other the other object.
     * @return `true` if [other] is the same handshake.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresHandshakeModel && facts == other.facts

    /**
     * Hashes the handshake.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the handshake, never a secret.
     *
     * @return the handshake as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresHandshakeModel(channelBinding=$channelBinding, negotiation=$negotiation, " +
            "isClassicAllowed=$isClassicAllowed)"
}
