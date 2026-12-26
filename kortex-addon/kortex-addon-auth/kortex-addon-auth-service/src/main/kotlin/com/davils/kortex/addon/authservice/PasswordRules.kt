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
import com.davils.kortex.addon.authservice.internal.configuration.bounded
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * What a new password has to fulfil.
 *
 * The rules follow NIST SP 800-63B: length counts, and no mix of digits and signs is demanded, because it makes
 * passwords predictable instead of strong. Lengths count characters as a person sees them typed, not bytes.
 *
 * Immutable and thread-safe.
 *
 * @property minimumLength the fewest characters, from [SHORTEST] to [LONGEST].
 * @property maximumLength the most characters, from [ACCEPTED] to [LONGEST].
 * @property isPersonalRefused whether a password that contains an identifier of its user is refused.
 * @since 1.0.0
 */
@Serializable
public class PasswordRules(
    public val minimumLength: Int = DEFAULT_MINIMUM,
    public val maximumLength: Int = DEFAULT_MAXIMUM,
    @SerialName("refusePersonal")
    public val isPersonalRefused: Boolean = true,
) : Validatable {
    private val facts: List<Any?> get() = listOf(minimumLength, maximumLength, isPersonalRefused)

    /**
     * Requires lengths in their ranges that fit each other.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::minimumLength, minimumLength, SHORTEST..LONGEST)
        bounded(::maximumLength, maximumLength, ACCEPTED..LONGEST)
        val isOrdered = minimumLength <= maximumLength
        val message = "must not be more than maximumLength"
        if (!isOrdered) fail(::minimumLength, message, ViolationCodes.INVALID_PASSWORD_RULES)
    }

    /**
     * Compares the rules.
     *
     * @param other the other object.
     * @return `true` if [other] is the same rules.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PasswordRules && facts == other.facts

    /**
     * Hashes the rules.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the rules.
     *
     * @return the rules as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PasswordRules(length=$minimumLength..$maximumLength, isPersonalRefused=$isPersonalRefused)"

    /**
     * The limits of the rules.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The smallest [minimumLength] a tenant may set.
         *
         * @since 1.0.0
         */
        public const val SHORTEST: Int = 8

        /**
         * The smallest [maximumLength], so that a long passphrase is always accepted.
         *
         * @since 1.0.0
         */
        public const val ACCEPTED: Int = 64

        /**
         * The largest length.
         *
         * @since 1.0.0
         */
        public const val LONGEST: Int = 1_024

        /**
         * The [minimumLength] unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MINIMUM: Int = 12

        /**
         * The [maximumLength] unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_MAXIMUM: Int = 256
    }
}
