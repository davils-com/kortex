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
import com.davils.kortex.addon.postgres.internal.DEFAULT_EXPOSED_FETCH
import com.davils.kortex.addon.postgres.internal.MAX_BUFFER
import com.davils.kortex.addon.postgres.internal.bounded
import com.davils.kostgres.core.Limits
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The queries of a [PostgresModel] with Exposed.
 *
 * Immutable and thread-safe.
 *
 * @property isEnabled whether the service uses Exposed.
 * @property fetchSize how many rows are fetched at once, from 1 to 100000.
 * @property streamBuffer how many rows a stream holds back, up to 65536.
 * @since 1.0.0
 */
@Serializable
public class PostgresExposedModel(
    @SerialName("enabled")
    public val isEnabled: Boolean = false,
    public val fetchSize: Int = DEFAULT_EXPOSED_FETCH,
    public val streamBuffer: Int = DEFAULT_BUFFER,
) : Validatable {
    private val facts: List<Any?> get() = listOf(isEnabled, fetchSize, streamBuffer)

    /**
     * Requires every value of the queries to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        bounded(::fetchSize, fetchSize, 1..Limits.MAX_FETCH_SIZE)
        bounded(::streamBuffer, streamBuffer, 1..MAX_BUFFER)
    }

    /**
     * Compares the queries.
     *
     * @param other the other object.
     * @return `true` if [other] is the same queries.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresExposedModel && facts == other.facts

    /**
     * Hashes the queries.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the queries, never a secret.
     *
     * @return the queries as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresExposedModel(isEnabled=$isEnabled, fetchSize=$fetchSize, streamBuffer=$streamBuffer)"
}
