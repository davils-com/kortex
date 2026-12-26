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

package com.davils.kortex.addon.authservice.internal.store

import com.davils.kore.core.outcome.Outcome
import com.davils.kostgres.core.Transactions
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.replica.ReadPreference
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.core.transaction.Isolation
import com.davils.kostgres.core.transaction.Transaction
import com.davils.kostgres.core.transaction.TransactionOptionsBuilder
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid

internal class TenantDatabase(private val database: Transactions) {
    suspend fun <T> write(tenant: Uuid, block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure> =
        database.transaction({ bounded() }) {
            enter(tenant)
            block()
        }

    suspend fun <T> across(block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure> =
        database.transaction({ bounded() }) { block() }

    suspend fun <T> read(tenant: Uuid, block: suspend Transaction.() -> T): Outcome<T, DatabaseFailure> {
        val options: TransactionOptionsBuilder.() -> Unit = {
            bounded()
            preference = ReadPreference.Primary
        }
        return database.read(options) {
            enter(tenant)
            block()
        }
    }

    private suspend fun Transaction.enter(tenant: Uuid) {
        val entered = statement("select set_config('kortex_auth.tenant', :tenant, true) as entered") {
            text(name = "tenant", value = "$tenant")
        }
        single(entered) { }.bind()
    }

    private fun TransactionOptionsBuilder.bounded() {
        operation = "auth"
        isolation = Isolation.ReadCommitted
        lockTimeout = 2.seconds
        statementTimeout = 3.seconds
        timeout = 5.seconds
    }
}
