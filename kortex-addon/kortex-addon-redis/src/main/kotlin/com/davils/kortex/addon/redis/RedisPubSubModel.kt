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
import com.davils.kortex.addon.redis.internal.bounded
import com.davils.kredis.pubsub.Overflow
import com.davils.kredis.pubsub.PubSubBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The Pub/Sub of a [RedisModel].
 *
 * Immutable and thread-safe.
 *
 * @property isEnabled whether the service subscribes to channels.
 * @property bufferCapacity how many messages a slow subscriber holds back, up to 65536.
 * @property overflow which messages a subscriber loses that is too slow.
 * @since 1.0.0
 */
@Serializable
public class RedisPubSubModel(
    @SerialName("enabled")
    public val isEnabled: Boolean = false,
    public val bufferCapacity: Int = PubSubBuilder.DEFAULT_BUFFER_CAPACITY,
    public val overflow: Overflow = Overflow.DropOldest,
) : Validatable {
    private val facts: List<Any?> get() = listOf(isEnabled, bufferCapacity, overflow)

    /**
     * Requires every value of the subscriptions to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::bufferCapacity, bufferCapacity, 1..PubSubBuilder.MAX_BUFFER_CAPACITY)
    }

    /**
     * Compares the subscriptions.
     *
     * @param other the other object.
     * @return `true` if [other] is the same subscriptions.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisPubSubModel && facts == other.facts

    /**
     * Hashes the subscriptions.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the subscriptions, never a secret.
     *
     * @return the subscriptions as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "RedisPubSubModel(isEnabled=$isEnabled, bufferCapacity=$bufferCapacity, overflow=$overflow)"
}
