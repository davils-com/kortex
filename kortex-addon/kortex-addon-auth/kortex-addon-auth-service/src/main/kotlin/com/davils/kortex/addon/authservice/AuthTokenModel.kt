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

package com.davils.kortex.addon.authservice

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.authservice.internal.configuration.between
import com.davils.kortex.addon.authservice.internal.configuration.page
import com.davils.kortex.addon.authservice.internal.configuration.root
import com.davils.kortex.addon.authservice.internal.configuration.shown
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * The tokens the applications and the agents get, and where they get them.
 *
 * Immutable and thread-safe.
 *
 * @property address the public address of the service, such as `https://login.example.org`; the issuer of a tenant is
 * `<address>/auth/<tenant>`, so a changed one makes every token useless. The first origin of [AuthPartyModel] by
 * default.
 * @property loginPage the page of the frontend an application sends its users to, with the placeholder `{token}` and,
 * where the frontend needs it, `{tenant}`. Put the token behind a `#`. The path `/login` of the first origin by
 * default.
 * @property algorithm how the tokens are signed.
 * @property accessTime how long an access token is valid.
 * @property offlineTime how long an application with the scope `offline_access` may go on without its user.
 * @property keyAge how old a key that signs tokens gets before the next one takes over.
 * @since 1.0.0
 */
@Serializable
public class AuthTokenModel(
    public val address: String? = null,
    public val loginPage: String? = null,
    public val algorithm: TokenAlgorithm = TokenAlgorithm.Es384,
    @Serializable(with = DurationText::class)
    public val accessTime: Duration = 5.minutes,
    @Serializable(with = DurationText::class)
    public val offlineTime: Duration = 90.days,
    @Serializable(with = DurationText::class)
    public val keyAge: Duration = 90.days,
) : Validatable {
    private val facts: List<Any?> get() = listOf(address, loginPage, algorithm, accessTime, offlineTime, keyAge)

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        root(::address, address)
        page(::loginPage, loginPage)
        between(property = ::accessTime, duration = accessTime, range = Limits.accesses)
        between(property = ::offlineTime, duration = offlineTime, range = Limits.offline)
        between(property = ::keyAge, duration = keyAge, range = Limits.keyAges)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthTokenModel && facts == other.facts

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
    override fun toString(): String = "AuthTokenModel(address=${shown(address)}, loginPage=${shown(loginPage)}, " +
        "algorithm=$algorithm, accessTime=$accessTime, offlineTime=$offlineTime, keyAge=$keyAge)"
}
