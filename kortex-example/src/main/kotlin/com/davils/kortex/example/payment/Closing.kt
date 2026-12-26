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

package com.davils.kortex.example.payment

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.job.JobDefinition
import com.davils.kortex.addon.job.JobScope
import com.davils.kortex.addon.job.jobDefinition
import com.davils.kortex.addon.postgres.Postgres
import com.davils.kostgres.core.statement.statement
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.every
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val CLOSE: String =
    "with closed as (update booking set closed_with = :due where closed_with is null returning key) " +
        "insert into closing (due, payments) select :due, count(*) from closed"
private val period: Duration = 1.minutes
private val limit: Duration = 20.seconds

internal val closing: JobDefinition = jobDefinition(JobId("payment.closing"), every(period)) {
    timeout = limit
    retry { maxAttempts = 3 }
    action { close() }
}

private suspend fun JobScope.close() {
    val session = checkNotNull(addon(Postgres)) { "The database is not open" }
    val closed = session.database.transaction {
        execute(statement(CLOSE) { instant(name = "due", value = scheduledAt) }).bind()
    }
    check(closed is Outcome.Success) { "The period was not closed: $closed" }
}
