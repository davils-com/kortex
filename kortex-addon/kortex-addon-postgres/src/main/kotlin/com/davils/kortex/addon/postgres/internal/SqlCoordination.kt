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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.postgres.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.CoordinationNames
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.core.coordination.campaigned
import com.davils.kostgres.core.Transactions
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.lock.LockKey
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.statement.Statement
import com.davils.kostgres.core.transaction.Isolation
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.core.transaction.TransactionOptionsBuilder
import kotlinx.coroutines.flow.Flow
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class SqlCoordination(
    private val database: Transactions,
    tables: CoordinationTables,
    private val service: String,
    private val timeSource: TimeSource.WithComparableMarks,
    private val clock: Clock,
) : Coordination {
    private val statements: CoordinationStatements = CoordinationStatements(tables = tables, service = service)

    override fun campaign(lease: String, holder: String, ttl: Duration): Flow<Leadership> {
        val isValid = CoordinationNames.isCampaign(lease = lease, holder = holder, ttl = ttl)
        require(isValid) { "The lease, the holder or the ttl is invalid" }
        return campaigned(
            ttl = ttl,
            timeSource = timeSource,
            clock = clock,
            acquire = { acquired(lease = lease, holder = holder, ttl = ttl) },
            release = { fence -> val _ = written { execute(statements.release(lease, fence)).bind() } },
        )
    }

    override suspend fun claim(
        lease: String,
        fence: Fence,
        key: String,
        retention: Duration,
    ): Outcome<Claim, CoordinationFailure> {
        val isValid = isNamed(lease, key) && retention in CoordinationNames.retentions
        if (!isValid) return Outcome.Failure(CoordinationFailure.Invalid)
        return fenced(lease, fence) {
            execute(statements.forgetClaims()).bind()
            val claims = count(statements.countClaims(CoordinationNames.MAX_CLAIMS))
            val isRoom = claims < CoordinationNames.MAX_CLAIMS || has(statements.findClaim(lease, key))
            val claimed = statements.claim(lease = lease, fence = fence, key = key, retention = retention)
            Outcome.Failure(CoordinationFailure.Unavailable).takeUnless { isRoom }
                ?: Outcome.Success(Claim.CLAIMED.takeIf { execute(claimed).bind() == 1L } ?: Claim.TAKEN)
        }
    }

    override suspend fun load(lease: String, key: String): Outcome<String?, CoordinationFailure> {
        if (!isNamed(lease, key)) return Outcome.Failure(CoordinationFailure.Invalid)
        val options: TransactionOptionsBuilder.() -> Unit = {
            bounded()
            preference = ReadPreference.Primary
        }
        val read = database.read(options) {
            single(statements.load(lease, key), CoordinationStatements::valueOf).bind()
        }
        return read.coordinated()
    }

    override suspend fun save(
        lease: String,
        fence: Fence,
        key: String,
        value: String,
    ): Outcome<Unit, CoordinationFailure> {
        val isValid = isNamed(lease, key) && value.length <= CoordinationNames.MAX_VALUE_LENGTH && NUL !in value
        if (!isValid) return Outcome.Failure(CoordinationFailure.Invalid)
        return fenced(lease, fence) {
            val records = count(statements.countRecords(CoordinationNames.MAX_RECORDS))
            val isRoom = records < CoordinationNames.MAX_RECORDS || has(statements.load(lease, key))
            val saved = statements.save(lease = lease, fence = fence, key = key, value = value)
            if (isRoom) execute(saved).bind()
            Outcome.Success(Unit).takeIf { isRoom } ?: Outcome.Failure(CoordinationFailure.Invalid)
        }
    }

    override suspend fun remove(lease: String, fence: Fence, key: String): Outcome<Unit, CoordinationFailure> {
        if (!isNamed(lease, key)) return Outcome.Failure(CoordinationFailure.Invalid)
        return fenced(lease, fence) {
            execute(statements.remove(lease, key)).bind()
            Outcome.Success(Unit)
        }
    }

    override fun toString(): String = "SqlCoordination($service)"

    private suspend fun acquired(lease: String, holder: String, ttl: Duration): Acquisition {
        val outcome = written {
            lock(LockKey.of("kortex.coordination/$service/$lease")).bind()
            val renewed = single(statements.renew(lease, holder, ttl), CoordinationStatements::fenceOf).bind()
            renewed ?: single(statements.take(lease, holder, ttl), CoordinationStatements::fenceOf).bind()
        }
        return when (outcome) {
            is Outcome.Success -> outcome.value?.let(Acquisition::Held) ?: Acquisition.Refused
            is Outcome.Failure -> Acquisition.Failed
        }
    }

    private suspend fun <T> fenced(
        lease: String,
        fence: Fence,
        block: suspend Transaction.() -> Outcome<T, CoordinationFailure>,
    ): Outcome<T, CoordinationFailure> {
        val outcome = written {
            val isHeld = has(statements.hold(lease, fence))
            Outcome.Failure(CoordinationFailure.Fenced).takeUnless { isHeld } ?: block()
        }
        return when (outcome) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> outcome
        }
    }

    private suspend fun <T> written(block: suspend Transaction.() -> T): Outcome<T, CoordinationFailure> {
        val options: TransactionOptionsBuilder.() -> Unit = { bounded() }
        val outcome = database.transaction(options) {
            single(CoordinationStatements.durable) { }.bind()
            block()
        }
        return outcome.coordinated()
    }

    private suspend fun Transaction.count(statement: Statement): Long =
        single(statement, CoordinationStatements::countOf).bind() ?: 0L

    private suspend fun Transaction.has(statement: Statement): Boolean = single(statement) { }.bind() != null

    private fun TransactionOptionsBuilder.bounded() {
        operation = "coordination"
        isolation = Isolation.ReadCommitted
        isRetried = false
        lockTimeout = 2.seconds
        statementTimeout = 3.seconds
        timeout = 5.seconds
    }

    private fun isNamed(lease: String, key: String): Boolean =
        CoordinationNames.isLease(lease) && CoordinationNames.isKey(key)

    private fun <T> Outcome<T, DatabaseFailure>.coordinated(): Outcome<T, CoordinationFailure> = when (this) {
        is Outcome.Success -> this
        is Outcome.Failure -> Outcome.Failure(coordinationFailureOf(failure))
    }

    private companion object {
        const val NUL: Char = '\u0000'
    }
}
