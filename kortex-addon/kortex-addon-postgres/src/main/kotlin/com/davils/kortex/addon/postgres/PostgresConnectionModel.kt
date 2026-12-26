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
import com.davils.kortex.addon.postgres.internal.MAX_CACHE
import com.davils.kortex.addon.postgres.internal.MAX_THRESHOLD
import com.davils.kortex.addon.postgres.internal.bounded
import com.davils.kortex.addon.postgres.internal.notLonger
import com.davils.kortex.addon.postgres.internal.wholeSeconds
import com.davils.kortex.core.configuration.DurationText
import com.davils.kostgres.core.Limits
import com.davils.kostgres.core.connection.ConnectionBuilder
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The connections of a [PostgresModel].
 *
 * Immutable and thread-safe.
 *
 * @property connectTimeout how long a connection is attempted, in whole seconds.
 * @property loginTimeout how long connecting, TLS and the login take together, in whole seconds and not shorter than
 * [connectTimeout].
 * @property socketTimeout how long an answer is awaited before the connection counts as broken, in whole seconds.
 * @property cancelTimeout how long the cancellation of a statement takes at most, in whole seconds.
 * @property prepareThreshold after how many executions a statement is prepared on the server, from 0 for never to 1000;
 * `null` for the default of the profile.
 * @property statementCacheSize how many statements a connection keeps prepared, up to 10000.
 * @property fetchSize how many rows are fetched at once, from 1 to 100000.
 * @property isBatchRewritten whether a batch of inserts is sent as one statement.
 * @since 1.0.0
 */
@Serializable
public class PostgresConnectionModel(
    @Serializable(with = DurationText::class)
    public val connectTimeout: Duration = ConnectionBuilder.DEFAULT_CONNECT_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val loginTimeout: Duration = ConnectionBuilder.DEFAULT_LOGIN_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val socketTimeout: Duration = ConnectionBuilder.DEFAULT_SOCKET_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val cancelTimeout: Duration = ConnectionBuilder.DEFAULT_CANCEL_TIMEOUT,
    public val prepareThreshold: Int? = null,
    public val statementCacheSize: Int = ConnectionBuilder.DEFAULT_STATEMENT_CACHE_SIZE,
    public val fetchSize: Int = ConnectionBuilder.DEFAULT_FETCH_SIZE,
    @SerialName("rewriteBatches")
    public val isBatchRewritten: Boolean = true,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            connectTimeout,
            loginTimeout,
            socketTimeout,
            cancelTimeout,
            prepareThreshold,
            statementCacheSize,
            fetchSize,
            isBatchRewritten,
        )

    /**
     * Requires every value of the connections to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        wholeSeconds(::connectTimeout, connectTimeout)
        wholeSeconds(::loginTimeout, loginTimeout)
        notLonger(property = ::connectTimeout, duration = connectTimeout, other = ::loginTimeout, limit = loginTimeout)
        wholeSeconds(::socketTimeout, socketTimeout)
        wholeSeconds(::cancelTimeout, cancelTimeout)
        prepareThreshold?.let { count -> bounded(::prepareThreshold, count, 0..MAX_THRESHOLD) }
        bounded(::statementCacheSize, statementCacheSize, 0..MAX_CACHE)
        bounded(::fetchSize, fetchSize, 1..Limits.MAX_FETCH_SIZE)
    }

    /**
     * Compares the connections.
     *
     * @param other the other object.
     * @return `true` if [other] is the same connections.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresConnectionModel && facts == other.facts

    /**
     * Hashes the connections.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the connections, never a secret.
     *
     * @return the connections as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "PostgresConnectionModel(connectTimeout=$connectTimeout, loginTimeout=$loginTimeout, " +
            "socketTimeout=$socketTimeout, cancelTimeout=$cancelTimeout, " +
            "prepareThreshold=${prepareThreshold ?: "none"}, statementCacheSize=$statementCacheSize, " +
            "fetchSize=$fetchSize, isBatchRewritten=$isBatchRewritten)"
}
