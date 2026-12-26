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
import com.davils.kortex.addon.postgres.internal.MAX_ATTEMPTS
import com.davils.kortex.addon.postgres.internal.bounded
import com.davils.kortex.addon.postgres.internal.notLonger
import com.davils.kortex.addon.postgres.internal.positive
import com.davils.kortex.addon.postgres.internal.shorter
import com.davils.kortex.core.configuration.DurationText
import com.davils.kostgres.core.resilience.ResilienceBuilder
import com.davils.kostgres.core.transaction.Isolation
import com.davils.kostgres.core.transaction.TransactionBuilder
import kotlinx.serialization.Serializable
import kotlin.time.Duration

/**
 * The defaults of the transactions of a [PostgresModel].
 *
 * Immutable and thread-safe.
 *
 * @property isolation the isolation.
 * @property lockTimeout how long a statement waits for a lock, shorter than [statementTimeout].
 * @property statementTimeout how long a statement runs, not longer than [timeout].
 * @property idleTimeout how long a transaction may do nothing.
 * @property timeout how long a transaction runs.
 * @property attempts how often a transaction that certainly had no effect is attempted, from 1 to 10.
 * @since 1.0.0
 */
@Serializable
public class PostgresTransactionModel(
    public val isolation: Isolation = Isolation.ReadCommitted,
    @Serializable(with = DurationText::class)
    public val lockTimeout: Duration = TransactionBuilder.DEFAULT_LOCK_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val statementTimeout: Duration = TransactionBuilder.DEFAULT_STATEMENT_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val idleTimeout: Duration = TransactionBuilder.DEFAULT_IDLE_TIMEOUT,
    @Serializable(with = DurationText::class)
    public val timeout: Duration = TransactionBuilder.DEFAULT_TIMEOUT,
    public val attempts: Int = ResilienceBuilder.DEFAULT_ATTEMPTS,
) : Validatable {
    private val facts: List<Any?>
        get() = listOf(
            isolation,
            lockTimeout,
            statementTimeout,
            idleTimeout,
            timeout,
            attempts,
        )

    /**
     * Requires every value of the transactions to be one the start accepts.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        positive(::lockTimeout, lockTimeout)
        shorter(property = ::lockTimeout, duration = lockTimeout, other = ::statementTimeout, limit = statementTimeout)
        positive(::statementTimeout, statementTimeout)
        notLonger(property = ::statementTimeout, duration = statementTimeout, other = ::timeout, limit = timeout)
        positive(::idleTimeout, idleTimeout)
        positive(::timeout, timeout)
        bounded(::attempts, attempts, 1..MAX_ATTEMPTS)
    }

    /**
     * Compares the transactions.
     *
     * @param other the other object.
     * @return `true` if [other] is the same transactions.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is PostgresTransactionModel && facts == other.facts

    /**
     * Hashes the transactions.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the transactions, never a secret.
     *
     * @return the transactions as text.
     * @since 1.0.0
     */
    override fun toString(): String = "PostgresTransactionModel(isolation=$isolation, lockTimeout=$lockTimeout, " +
        "statementTimeout=$statementTimeout, idleTimeout=$idleTimeout, timeout=$timeout, attempts=$attempts)"
}
