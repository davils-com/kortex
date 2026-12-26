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

package com.davils.kortex.addon.postgres.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.extension.StartRefusedException
import com.davils.kostgres.core.Database
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement

private const val QUESTION: String =
    "select current_setting('synchronous_standby_names') = '' and exists (select from pg_stat_replication) as risky"

internal class Standbys(private val database: Database) {
    suspend fun refuseAsynchronous() {
        val answer = database.transaction { single(statement(QUESTION)) { row -> row["risky", SqlType.Bool] }.bind() }
        val reason = when (answer) {
            is Outcome.Success -> ASYNCHRONOUS.takeIf { answer.value == true }
            is Outcome.Failure -> "The replication of the database cannot be checked: ${answer.failure.message}"
        }
        if (reason != null) throw StartRefusedException(reason)
    }

    private companion object {
        const val ASYNCHRONOUS: String = "The coordination needs synchronous standbys, but synchronous_standby_names " +
            "of the database is empty; a failover would forget the last leases and claims"
    }
}
