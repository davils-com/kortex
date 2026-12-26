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
import com.davils.kortex.addon.authservice.internal.configuration.bounded
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/**
 * How a login works and how long it counts.
 *
 * Immutable and thread-safe.
 *
 * @property isSecondFactorRequired whether every user needs a second factor; who has none sets one up during the login.
 * @property totp the digest of the codes of an authenticator app; many apps know [TotpDigest.Sha1] only.
 * @property attemptTime how long a user has for the second factor.
 * @property proofTime how long a login counts as fresh; after it a user proves a factor again before changing one.
 * @property idleTime how long a session lasts without a call.
 * @property longestTime how long a session lasts at most.
 * @property parallelism how many passwords an instance checks at once; each takes a core for a moment.
 * @property queue how many more wait for it; the rest is refused with 503.
 * @since 1.0.0
 */
@Serializable
public class AuthLoginModel(
    @SerialName("requireSecondFactor")
    public val isSecondFactorRequired: Boolean = false,
    public val totp: TotpDigest = TotpDigest.Sha1,
    @Serializable(with = DurationText::class)
    public val attemptTime: Duration = 5.minutes,
    @Serializable(with = DurationText::class)
    public val proofTime: Duration = 10.minutes,
    @Serializable(with = DurationText::class)
    public val idleTime: Duration = 12.hours,
    @Serializable(with = DurationText::class)
    public val longestTime: Duration = 30.days,
    public val parallelism: Int = Limits.DEFAULT_PARALLELISM,
    public val queue: Int = Limits.DEFAULT_QUEUE,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            isSecondFactorRequired,
            totp,
            attemptTime,
            proofTime,
            idleTime,
            longestTime,
            parallelism,
            queue,
        )

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        between(property = ::attemptTime, duration = attemptTime, range = Limits.attempts)
        between(property = ::proofTime, duration = proofTime, range = Limits.proofs)
        between(property = ::idleTime, duration = idleTime, range = Limits.sessions)
        between(property = ::longestTime, duration = longestTime, range = Limits.sessions)
        bounded(::parallelism, parallelism, 1..Limits.MAX_PARALLELISM)
        bounded(::queue, queue, 0..Limits.MAX_QUEUE)
        val isOrdered = idleTime <= longestTime
        if (!isOrdered) fail(::idleTime, "must not be longer than longestTime", ViolationCodes.INVALID_DURATION)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthLoginModel && facts == other.facts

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
    override fun toString(): String = "AuthLoginModel(isSecondFactorRequired=$isSecondFactorRequired, totp=$totp, " +
        "attemptTime=$attemptTime, proofTime=$proofTime, idleTime=$idleTime, longestTime=$longestTime, " +
        "parallelism=$parallelism, queue=$queue)"
}
