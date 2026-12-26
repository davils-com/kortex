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
import com.davils.kortex.addon.postgres.internal.DEFAULT_ATTEMPTS
import com.davils.kortex.addon.postgres.internal.DEFAULT_BATCH
import com.davils.kortex.addon.postgres.internal.DEFAULT_OUTBOX_SCHEMA
import com.davils.kortex.addon.postgres.internal.MAX_BATCH
import com.davils.kortex.addon.postgres.internal.MAX_DELIVERIES
import com.davils.kortex.addon.postgres.internal.atLeast
import com.davils.kortex.addon.postgres.internal.between
import com.davils.kortex.addon.postgres.internal.bounded
import com.davils.kortex.addon.postgres.internal.identifier
import com.davils.kortex.addon.postgres.internal.notLonger
import com.davils.kortex.addon.postgres.internal.positive
import com.davils.kortex.addon.postgres.internal.shorter
import com.davils.kortex.addon.postgres.internal.shown
import com.davils.kortex.core.configuration.DurationText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The transactional outbox of a [PostgresModel].
 *
 * Immutable and thread-safe.
 *
 * @property isEnabled whether the service has an outbox.
 * @property schema the schema of its tables.
 * @property batchSize how many messages are taken at once, up to 1000.
 * @property pollInterval how often new messages are looked for, from 10 milliseconds to 1 hour.
 * @property lease how long a batch belongs to one instance, up to 1 hour.
 * @property publishTimeout how long publishing a message takes at most, shorter than [lease].
 * @property maxAttempts after how many attempts a message is a dead letter, up to 10000.
 * @property retry how long the second attempt waits, not longer than [maxRetry].
 * @property maxRetry how long an attempt waits at most.
 * @since 1.0.0
 */
@Serializable
public class PostgresOutboxModel(
    @SerialName("enabled")
    public val isEnabled: Boolean = false,
    public val schema: String = DEFAULT_OUTBOX_SCHEMA,
    public val batchSize: Int = DEFAULT_BATCH,
    @Serializable(with = DurationText::class)
    public val pollInterval: Duration = 1.seconds,
    @Serializable(with = DurationText::class)
    public val lease: Duration = 1.minutes,
    @Serializable(with = DurationText::class)
    public val publishTimeout: Duration = 10.seconds,
    public val maxAttempts: Int = DEFAULT_ATTEMPTS,
    @Serializable(with = DurationText::class)
    public val retry: Duration = 1.seconds,
    @Serializable(with = DurationText::class)
    public val maxRetry: Duration = 5.minutes,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            isEnabled,
            schema,
            batchSize,
            pollInterval,
            lease,
            publishTimeout,
            maxAttempts,
            retry,
            maxRetry,
        )

    /**
     * Requires every value of the outbox to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        identifier(::schema, schema)
        bounded(::batchSize, batchSize, 1..MAX_BATCH)
        between(property = ::pollInterval, duration = pollInterval, range = 10.milliseconds..1.hours)
        between(property = ::lease, duration = lease, range = 2.milliseconds..1.hours)
        atLeast(property = ::publishTimeout, duration = publishTimeout, minimum = 1.milliseconds)
        shorter(property = ::publishTimeout, duration = publishTimeout, other = ::lease, limit = lease)
        bounded(::maxAttempts, maxAttempts, 1..MAX_DELIVERIES)
        positive(::retry, retry)
        notLonger(property = ::retry, duration = retry, other = ::maxRetry, limit = maxRetry)
        positive(::maxRetry, maxRetry)
    }

    /**
     * Compares the outbox.
     *
     * @param other the other object.
     * @return `true` if [other] is the same outbox.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresOutboxModel && facts == other.facts

    /**
     * Hashes the outbox.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the outbox, never a secret.
     *
     * @return the outbox as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresOutboxModel(isEnabled=$isEnabled, schema=${shown(schema)}, batchSize=$batchSize, " +
            "pollInterval=$pollInterval, lease=$lease, publishTimeout=$publishTimeout, maxAttempts=$maxAttempts, " +
            "retry=$retry, maxRetry=$maxRetry)"
}
