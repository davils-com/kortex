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
import com.davils.kortex.addon.redis.internal.LEAST_REPLY
import com.davils.kortex.addon.redis.internal.atLeast
import com.davils.kortex.addon.redis.internal.bounded
import com.davils.kredis.core.Limits
import com.davils.kredis.core.reply.ReplyLimitsBuilder
import kotlinx.serialization.Serializable

/**
 * How much a [RedisModel] accepts from a server, so that a reply cannot exhaust the memory of the service.
 *
 * Immutable and thread-safe.
 *
 * @property maxBulkLength the most bytes of one value, up to 512 MiB.
 * @property maxElements the most elements of a reply.
 * @property maxReplyBytes the most bytes of a reply, at least 65536.
 * @since 1.0.0
 */
@Serializable
public class RedisLimitModel(
    public val maxBulkLength: Int = ReplyLimitsBuilder.DEFAULT_MAX_BULK_LENGTH,
    public val maxElements: Long = ReplyLimitsBuilder.DEFAULT_MAX_ELEMENTS,
    public val maxReplyBytes: Long = ReplyLimitsBuilder.DEFAULT_MAX_REPLY_BYTES,
) : Validatable {
    private val facts: List<Any?> get() = listOf(maxBulkLength, maxElements, maxReplyBytes)

    /**
     * Requires every value of the limits to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::maxBulkLength, maxBulkLength, 1..Limits.MAX_BULK_LENGTH)
        atLeast(property = ::maxElements, value = maxElements, minimum = 1L)
        atLeast(property = ::maxReplyBytes, value = maxReplyBytes, minimum = LEAST_REPLY)
    }

    /**
     * Compares the limits.
     *
     * @param other the other object.
     * @return `true` if [other] is the same limits.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RedisLimitModel && facts == other.facts

    /**
     * Hashes the limits.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the limits, never a secret.
     *
     * @return the limits as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "RedisLimitModel(maxBulkLength=$maxBulkLength, maxElements=$maxElements, maxReplyBytes=$maxReplyBytes)"
}
