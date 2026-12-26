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

package com.davils.kortex.addon.redis

import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.redis.internal.shown
import com.davils.kortex.addon.redis.internal.shownSecret
import com.davils.kortex.addon.redis.internal.user
import kotlinx.serialization.Serializable

/**
 * How a [RedisModel] logs in: with a password or with a password from a file.
 *
 * Immutable and thread-safe.
 *
 * @property user the name of the user of the access control list, or `null` for the default user.
 * @property password the password, a reference to a secret that is read once at the start.
 * @property passwordFile the name of a file of the directory `--secrets` with the password, which only its owner may
 * read; it is read again for every rotation, so that a changed password needs no restart.
 * @since 1.0.0
 */
@Serializable
public class RedisCredentialsModel(
    public val user: String? = null,
    public val password: Secret? = null,
    public val passwordFile: String? = null,
) : Validatable {
    private val facts: List<Any?> get() = listOf(user, password, passwordFile)

    /**
     * Requires every value of the credentials to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        user(::user, user)
        val isSingle = listOfNotNull(password, passwordFile).size == 1
        if (!isSingle) fail(::password, "needs either a password or a passwordFile", ViolationCodes.AMBIGUOUS_PASSWORD)
    }

    /**
     * Compares the credentials.
     *
     * @param other the other object.
     * @return `true` if [other] is the same credentials.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisCredentialsModel && facts == other.facts

    /**
     * Hashes the credentials.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the credentials, never a secret.
     *
     * @return the credentials as text.
     * @since 1.0.0
     */
    override fun toString(): String = "RedisCredentialsModel(user=${shown(user)}, password=${shownSecret(password)}, " +
        "passwordFile=${shown(passwordFile)})"
}
