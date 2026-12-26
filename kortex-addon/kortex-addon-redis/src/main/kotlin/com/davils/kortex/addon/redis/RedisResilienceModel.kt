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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.addon.redis.internal.MAX_ATTEMPTS
import com.davils.kortex.addon.redis.internal.bounded
import com.davils.kredis.core.resilience.ResilienceBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * How a [RedisModel] repeats what failed.
 *
 * Immutable and thread-safe.
 *
 * @property attempts how often a command that certainly had no effect is attempted, from 1 to 10.
 * @property isUncertainRetried whether a command that changes data is repeated although it may have had its effect.
 * @since 1.0.0
 */
@Serializable
public class RedisResilienceModel(
    public val attempts: Int = ResilienceBuilder.DEFAULT_ATTEMPTS,
    @SerialName("retryUncertain")
    public val isUncertainRetried: Boolean = false,
) : Validatable {
    private val facts: List<Any?> get() = listOf(attempts, isUncertainRetried)

    /**
     * Requires every value of the resilience to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::attempts, attempts, 1..MAX_ATTEMPTS)
    }

    /**
     * Compares the resilience.
     *
     * @param other the other object.
     * @return `true` if [other] is the same resilience.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisResilienceModel && facts == other.facts

    /**
     * Hashes the resilience.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the resilience, never a secret.
     *
     * @return the resilience as text.
     * @since 1.0.0
     */
    override fun toString(): String = "RedisResilienceModel(attempts=$attempts, isUncertainRetried=$isUncertainRetried)"
}
