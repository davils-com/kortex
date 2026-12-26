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

import com.davils.konfig.core.secret.Secret
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.role
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kortex.addon.postgres.internal.shownSecret
import kotlinx.serialization.Serializable

/**
 * How a role of a [PostgresModel] logs in: with a password, with a password from a file, or, with neither, with the
 * certificate of the TLS identity.
 *
 * Immutable and thread-safe.
 *
 * @property user the name of the role.
 * @property password the password, a reference to a secret that is read once at the start.
 * @property passwordFile the name of a file of the directory `--secrets` with the password, which only its owner may
 * read; it is read again for every rotation, so that a changed password needs no restart.
 * @since 1.0.0
 */
@Serializable
public class PostgresCredentialsModel(
    public val user: String = "",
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
        role(::user, user)
        val isAmbiguous = password != null && passwordFile != null
        if (isAmbiguous) fail(::passwordFile, "cannot be set next to password", ViolationCodes.AMBIGUOUS_PASSWORD)
    }

    /**
     * Compares the credentials.
     *
     * @param other the other object.
     * @return `true` if [other] is the same credentials.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresCredentialsModel && facts == other.facts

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
    override fun toString(): String =
        "PostgresCredentialsModel(user=${shown(user)}, password=${shownSecret(password)}, " +
            "passwordFile=${shown(passwordFile)})"
}
