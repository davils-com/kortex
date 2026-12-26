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
import com.davils.kore.core.collection.immutableSet
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.internal.configuration.clientRules
import com.davils.kortex.addon.authservice.internal.configuration.shown
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

/**
 * An application that gets tokens: the app or the website the users of a tenant sign in to, or an agent.
 *
 * ```yaml
 * - id: shop
 *   name: The shop
 *   redirects: [ "https://shop.example.org/callback" ]
 *   scopes: [ openid, profile, email ]
 *   audiences: [ orders, payment ]
 *   trusted: true
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property id the `client_id`, unique in the tenant. An agent that checks tokens has the name of its audience here.
 * @property name what a user sees when they are asked to let the application act for them.
 * @property authentication how it proves who it is.
 * @property isTrusted whether users are not asked, because the application belongs to the tenant itself.
 * @property isSecondFactorRequired whether a user needs a second factor for it.
 * @property isPushRequired whether it has to send its requests for a login directly to the service first, as RFC 9126
 * describes it, so that nobody can change them in the browser of the user.
 * @property keys the public keys of [ClientAuthentication.Key] as a JSON Web Key Set.
 * @property peer the SPIFFE ID of [ClientAuthentication.Peer].
 * @param allowedGrants how it may get tokens.
 * @param allowedRedirects the addresses a user may return to after a login.
 * @param allowedLogoutRedirects the addresses a user may return to after a logout.
 * @param allowedScopes the scopes it may ask for.
 * @param allowedAudiences the agents its tokens may be for.
 * @since 1.0.0
 */
@Serializable
public class OAuthClient(
    public val id: String = "",
    public val name: String = "",
    public val authentication: ClientAuthentication = ClientAuthentication.None,
    @SerialName("trusted")
    public val isTrusted: Boolean = false,
    @SerialName("requireSecondFactor")
    public val isSecondFactorRequired: Boolean = false,
    @SerialName("requirePush")
    public val isPushRequired: Boolean = false,
    public val keys: String? = null,
    public val peer: String? = null,
    @SerialName("grants")
    private val allowedGrants: Set<GrantKind> = setOf(GrantKind.AuthorizationCode, GrantKind.RefreshToken),
    @SerialName("redirects")
    private val allowedRedirects: List<String> = emptyList(),
    @SerialName("logoutRedirects")
    private val allowedLogoutRedirects: List<String> = emptyList(),
    @SerialName("scopes")
    private val allowedScopes: Set<String> = setOf("openid", "profile", "email"),
    @SerialName("audiences")
    private val allowedAudiences: Set<String> = emptySet(),
) : Validatable {
    /**
     * How it may get tokens; a user signs in to it by default.
     *
     * @since 1.0.0
     */
    @Transient
    public val grants: Set<GrantKind> = allowedGrants.immutableSet()

    /**
     * The addresses a user may return to after a login, compared letter by letter. The port of an address of the own
     * device, such as `http://127.0.0.1/callback`, does not count, because an app takes a free one.
     *
     * @since 1.0.0
     */
    @Transient
    public val redirects: List<String> = allowedRedirects.immutableList()

    /**
     * The addresses a user may return to after a logout, compared letter by letter.
     *
     * @since 1.0.0
     */
    @Transient
    public val logoutRedirects: List<String> = allowedLogoutRedirects.immutableList()

    /**
     * The scopes it may ask for. With `offline_access` it keeps getting tokens after the session of the user ended.
     *
     * @since 1.0.0
     */
    @Transient
    public val scopes: Set<String> = allowedScopes.immutableSet()

    /**
     * The agents its tokens may be for, by the audience each of them checks.
     *
     * @since 1.0.0
     */
    @Transient
    public val audiences: Set<String> = allowedAudiences.immutableSet()

    private val facts: List<Any?>
        get() = listOf(
            id,
            name,
            authentication,
            isTrusted,
            isSecondFactorRequired,
            isPushRequired,
            keys,
            peer,
            allowedGrants,
            allowedRedirects,
            allowedLogoutRedirects,
            allowedScopes,
            allowedAudiences,
        )

    /**
     * Requires every value to be one the service accepts, and everything the ways to get tokens need.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        clientRules(this@OAuthClient)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is OAuthClient && facts == other.facts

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
     * @return the client as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "OAuthClient(id=${shown(id)}, authentication=$authentication, grants=$grants, isTrusted=$isTrusted, " +
            "redirects=${shown(redirects)}, scopes=$scopes, audiences=$audiences)"
}
