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

package com.davils.kortex.addon.authservice

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.internal.configuration.domain
import com.davils.kortex.addon.authservice.internal.configuration.origins
import com.davils.kortex.addon.authservice.internal.configuration.shown
import com.davils.kortex.addon.authservice.internal.configuration.title
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * Who the users log in to: what a browser or a phone shows, and where the pages of the frontend are.
 *
 * Immutable and thread-safe.
 *
 * @property id the domain the passkeys of the users belong to, such as `example.org`; a changed one makes every
 * passkey useless.
 * @property name the name a user sees when a passkey is made.
 * @property isUserVerificationRequired whether a passkey asks for a fingerprint or a PIN, without which it is one
 * factor only.
 * @param allowedOrigins the origins of the frontends.
 * @since 1.0.0
 */
@Serializable
public class AuthPartyModel(
    public val id: String = "",
    public val name: String = "",
    @SerialName("requireUserVerification")
    public val isUserVerificationRequired: Boolean = true,
    @SerialName("origins")
    private val allowedOrigins: List<String> = emptyList(),
) : Validatable {
    /**
     * The origins of the frontends, such as `https://login.example.org`: of [id] or below it. No other page can log a
     * user in or change an account.
     *
     * @since 1.0.0
     */
    @Transient
    public val origins: List<String> = allowedOrigins.immutableList()

    private val facts: List<Any?> get() = listOf(id, name, isUserVerificationRequired, allowedOrigins)

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        domain(::id, id)
        title(::name, name)
        origins(property = ::origins, origins = origins, domain = id)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthPartyModel && facts == other.facts

    /**
     * Hashes the values.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the values.
     *
     * @return the model as text.
     * @since 1.0.0
     */
    override fun toString(): String = "AuthPartyModel(id=${shown(id)}, name=${shown(name)}, " +
        "isUserVerificationRequired=$isUserVerificationRequired, origins=${shown(origins)})"
}
