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

package com.davils.kortex.plugin.postgres

import com.davils.knot.configuration.core.secret.Secret
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.configuration.DurationText
import com.davils.kortex.configuration.TlsMaterial
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The section `postgres` of the configuration of a service: the servers, the credentials, the key material, the pool
 * and the timeouts of its database, turned into the configuration of [Postgres] by [PostgresSection].
 *
 * ```yaml
 * postgres:
 *   applicationName: orders
 *   endpoint:
 *     host: db.internal
 *     database: orders
 *   user: orders
 *   password: ${file:postgres/password}
 *   tls:
 *     anchors: [postgres/ca.pem]
 *   pool:
 *     maxSize: 20
 * ```
 *
 * TLS is on: the server is verified with the anchors of [tls] and never with the trust store of the JDK. [isPlaintext]
 * turns it off, allows a password in plain text with it and is meant for local development only. A password is a
 * [Secret], written as a reference such as `${file:postgres/password}`.
 *
 * Immutable and thread-safe.
 *
 * @property applicationName the name the server shows for the connections, 1 to 63 printable ASCII characters;
 *   required.
 * @property endpoint the servers and the database.
 * @property user the user; required.
 * @property password the password of [user], or `null` for none.
 * @property tls the key material of the connections.
 * @property isPlaintext whether TLS is off, written as `plaintext`; `false` by default.
 * @property pool the pool.
 * @property timeouts the timeouts of the connections.
 * @property isConnectedOnStart whether the start reaches the primary, written as `connectOnStart`; `true` by default.
 * @property drainTimeout how long the shutdown lets transactions finish.
 * @since 1.0.0
 */
@Serializable
public class PostgresModel(
    public val applicationName: String = "",
    public val endpoint: PostgresEndpoint = PostgresEndpoint(),
    public val user: String = "",
    public val password: Secret? = null,
    public val tls: TlsMaterial = TlsMaterial(),
    @SerialName("plaintext")
    public val isPlaintext: Boolean = false,
    public val pool: PostgresPool = PostgresPool(),
    public val timeouts: PostgresTimeouts = PostgresTimeouts(),
    @SerialName("connectOnStart")
    public val isConnectedOnStart: Boolean = true,
    @Serializable(with = DurationText::class)
    public val drainTimeout: Duration = PostgresBuilder.DEFAULT_DRAIN_TIMEOUT,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            applicationName,
            endpoint,
            user,
            password,
            tls,
            isPlaintext,
            pool,
            timeouts,
            isConnectedOnStart,
            drainTimeout,
        )

    /**
     * Requires an application name, a user and servers that name a database.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        within(::endpoint) { with(endpoint) { validate() } }
        if (applicationName.isBlank()) {
            fail(::applicationName, "must name the application", ViolationCodes.MISSING_APPLICATION_NAME)
        }
        if (user.isBlank()) fail(::user, "must name the user", ViolationCodes.MISSING_USER)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section, escaped, and never a secret.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String {
        val shownPassword = SafeText.REDACTED.takeIf { password != null } ?: "none"
        return "PostgresModel(applicationName=${SafeText.quoted(applicationName)}, endpoint=$endpoint, " +
            "user=${SafeText.quoted(user)}, password=$shownPassword, isPlaintext=$isPlaintext, pool=$pool, " +
            "timeouts=$timeouts, isConnectedOnStart=$isConnectedOnStart, drainTimeout=$drainTimeout)"
    }
}
