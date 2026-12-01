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

package com.davils.kortex.plugin.redis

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
 * The section `redis` of the configuration of a service: the server, the credentials, the key material, the pool and
 * the timeouts of its client, turned into the configuration of [Redis] by [RedisSection].
 *
 * ```yaml
 * redis:
 *   endpoint:
 *     host: cache.internal
 *   user: orders
 *   password: ${file:redis/password}
 *   tls:
 *     anchors: [redis/ca.pem]
 * ```
 *
 * TLS is on: the server is verified with the anchors of [tls] and never with the trust store of the JDK. [isPlaintext]
 * turns it off, allows credentials in plain text with it and is meant for local development only. A password is a
 * [Secret], written as a reference such as `${file:redis/password}`; without one the client sends no credentials.
 *
 * Immutable and thread-safe.
 *
 * @property endpoint the server and the database.
 * @property user the user of an ACL, or `null` for the default user.
 * @property password the password, or `null` to send no credentials.
 * @property tls the key material of the connections.
 * @property isPlaintext whether TLS is off, written as `plaintext`; `false` by default.
 * @property pool the pool.
 * @property timeouts the timeouts of the connections.
 * @property isConnectedOnStart whether the start reaches the server, written as `connectOnStart`; `true` by default.
 * @property drainTimeout how long the shutdown lets commands finish.
 * @since 1.0.0
 */
@Serializable
public class RedisModel(
    public val endpoint: RedisEndpoint = RedisEndpoint(),
    public val user: String? = null,
    public val password: Secret? = null,
    public val tls: TlsMaterial = TlsMaterial(),
    @SerialName("plaintext")
    public val isPlaintext: Boolean = false,
    public val pool: RedisPool = RedisPool(),
    public val timeouts: RedisTimeouts = RedisTimeouts(),
    @SerialName("connectOnStart")
    public val isConnectedOnStart: Boolean = true,
    @Serializable(with = DurationText::class)
    public val drainTimeout: Duration = RedisBuilder.DEFAULT_DRAIN_TIMEOUT,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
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
     * Requires a valid server and a password for a user.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        within(::endpoint) { with(endpoint) { validate() } }
        val isAnonymous = user != null && password == null
        if (isAnonymous) fail(::password, "must be set with a user", ViolationCodes.MISSING_PASSWORD)
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisModel && facts == other.facts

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
        val quotedUser = listOfNotNull(user).joinToString { name -> SafeText.quoted(name) }
        val shownUser = quotedUser.ifEmpty { "none" }
        val shownPassword = SafeText.REDACTED.takeIf { password != null } ?: "none"
        return "RedisModel(endpoint=$endpoint, user=$shownUser, password=$shownPassword, isPlaintext=$isPlaintext, " +
            "pool=$pool, timeouts=$timeouts, isConnectedOnStart=$isConnectedOnStart, drainTimeout=$drainTimeout)"
    }
}
