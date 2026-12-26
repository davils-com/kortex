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
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * How fast somebody may try passwords and codes, on all instances together.
 *
 * After the free attempts every further one has to wait, first for [pause] and then twice as long each time, at most
 * for [longestPause]. A login that succeeds forgets the attempts of the account. A device its user signed in with
 * before is counted by itself, so that strangers who try the password do not lock the user out.
 *
 * Immutable and thread-safe.
 *
 * @property attempts how many wrong attempts for one account are free.
 * @property recoveryTime after which time one of them is forgotten.
 * @property networkAttempts how many wrong attempts from one address are free, for all accounts together; an office
 * or a mobile network shares one.
 * @property networkRecoveryTime after which time one of them is forgotten.
 * @property pause the first pause.
 * @property longestPause the longest pause.
 * @property messages how many mails one person can be sent in a row, such as to reset a password.
 * @property messageRecoveryTime after which time one of them is forgotten.
 * @since 1.0.0
 */
@Serializable
public class AuthThrottleModel(
    public val attempts: Int = Limits.DEFAULT_ATTEMPTS,
    @Serializable(with = DurationText::class)
    public val recoveryTime: Duration = 30.minutes,
    public val networkAttempts: Int = Limits.DEFAULT_NETWORK_ATTEMPTS,
    @Serializable(with = DurationText::class)
    public val networkRecoveryTime: Duration = 30.seconds,
    @Serializable(with = DurationText::class)
    public val pause: Duration = 2.seconds,
    @Serializable(with = DurationText::class)
    public val longestPause: Duration = 15.minutes,
    public val messages: Int = Limits.DEFAULT_MESSAGES,
    @Serializable(with = DurationText::class)
    public val messageRecoveryTime: Duration = 1.hours,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            attempts,
            recoveryTime,
            networkAttempts,
            networkRecoveryTime,
            pause,
            longestPause,
            messages,
            messageRecoveryTime,
        )

    /**
     * Requires every value to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::attempts, attempts, 1..Limits.MAX_ATTEMPTS)
        bounded(::networkAttempts, networkAttempts, 1..Limits.MAX_NETWORK_ATTEMPTS)
        bounded(::messages, messages, 1..Limits.MAX_ATTEMPTS)
        between(property = ::recoveryTime, duration = recoveryTime, range = Limits.recoveries)
        between(property = ::networkRecoveryTime, duration = networkRecoveryTime, range = Limits.recoveries)
        between(property = ::messageRecoveryTime, duration = messageRecoveryTime, range = Limits.recoveries)
        between(property = ::pause, duration = pause, range = Limits.pauses)
        between(property = ::longestPause, duration = longestPause, range = Limits.pauses)
        val isOrdered = pause <= longestPause
        if (!isOrdered) fail(::pause, "must not be longer than longestPause", ViolationCodes.INVALID_DURATION)
    }

    /**
     * Compares the values.
     *
     * @param other the other object.
     * @return `true` if [other] says the same.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is AuthThrottleModel && facts == other.facts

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
    override fun toString(): String = "AuthThrottleModel(attempts=$attempts, recoveryTime=$recoveryTime, " +
        "networkAttempts=$networkAttempts, networkRecoveryTime=$networkRecoveryTime, pause=$pause, " +
        "longestPause=$longestPause, messages=$messages, messageRecoveryTime=$messageRecoveryTime)"
}
