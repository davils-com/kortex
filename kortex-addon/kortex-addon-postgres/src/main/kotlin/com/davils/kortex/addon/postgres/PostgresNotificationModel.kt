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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.postgres.internal.DEFAULT_BUFFER
import com.davils.kortex.addon.postgres.internal.MAX_BUFFER
import com.davils.kortex.addon.postgres.internal.atLeast
import com.davils.kortex.addon.postgres.internal.bounded
import com.davils.kortex.addon.postgres.internal.notLonger
import com.davils.kortex.addon.postgres.internal.positive
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The notifications of a [PostgresModel] with `LISTEN` and `NOTIFY`.
 *
 * Immutable and thread-safe.
 *
 * @property isEnabled whether the service listens.
 * @property bufferCapacity how many notifications a slow subscriber holds back, up to 65536.
 * @property pollInterval how often the connection is asked for notifications, at least 10 milliseconds.
 * @property retry how long the first attempt to connect again waits, not longer than [maxRetry].
 * @property maxRetry how long an attempt to connect again waits at most.
 * @since 1.0.0
 */
@Serializable
public class PostgresNotificationModel(
    @SerialName("enabled")
    public val isEnabled: Boolean = false,
    public val bufferCapacity: Int = DEFAULT_BUFFER,
    @Serializable(with = DurationText::class)
    public val pollInterval: Duration = 1.seconds,
    @Serializable(with = DurationText::class)
    public val retry: Duration = 100.milliseconds,
    @Serializable(with = DurationText::class)
    public val maxRetry: Duration = 10.seconds,
) : Validatable {
    private val facts: List<Any?> get() = listOf(isEnabled, bufferCapacity, pollInterval, retry, maxRetry)

    /**
     * Requires every value of the notifications to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::bufferCapacity, bufferCapacity, 1..MAX_BUFFER)
        atLeast(property = ::pollInterval, duration = pollInterval, minimum = 10.milliseconds)
        positive(::retry, retry)
        notLonger(property = ::retry, duration = retry, other = ::maxRetry, limit = maxRetry)
        positive(::maxRetry, maxRetry)
    }

    /**
     * Compares the notifications.
     *
     * @param other the other object.
     * @return `true` if [other] is the same notifications.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresNotificationModel && facts == other.facts

    /**
     * Hashes the notifications.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the notifications, never a secret.
     *
     * @return the notifications as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresNotificationModel(isEnabled=$isEnabled, bufferCapacity=$bufferCapacity, " +
            "pollInterval=$pollInterval, retry=$retry, maxRetry=$maxRetry)"
}
