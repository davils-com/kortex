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

package com.davils.kortex.addon.authservice.internal.session

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Records
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.kostgres.core.transaction.Transaction
import kotlin.uuid.Uuid

private const val ENDED: String = "session.end"

internal class SignOuts(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val rules: LoginRules,
) {
    private val guard = Guard(tools, rules)

    suspend fun list(tenant: Uuid, account: Uuid): Outcome<List<ListedSession>, DatabaseFailure> =
        database.read(tenant) { sessions(this, tenant).list(account, tools.clock.now()) }

    suspend fun end(tenant: Uuid, session: Session, ended: Uuid, origin: Origin): Outcome<Boolean, DatabaseFailure> =
        database.write(tenant) {
            val isEnded = sessions(this, tenant).end(id = ended, account = session.account, at = tools.clock.now())
            if (isEnded) record(tenant = tenant, session = session, origin = origin, outcome = "one")
            isEnded
        }

    suspend fun endOthers(tenant: Uuid, session: Session, origin: Origin): Outcome<Long, DatabaseFailure> =
        database.write(tenant) {
            val sessions = sessions(this, tenant)
            val count = sessions.endAll(account = session.account, except = session.id, at = tools.clock.now())
            record(tenant = tenant, session = session, origin = origin, outcome = "others")
            count
        }

    private fun sessions(transaction: Transaction, tenant: Uuid): Sessions =
        Sessions(transaction = transaction, tenant = tenant, rules = rules.session)

    private suspend fun Transaction.record(tenant: Uuid, session: Session, origin: Origin, outcome: String) {
        val step = guard.step(transaction = this, tenant = tenant, account = "${session.account}", origin = origin)
        val records = Records(transaction = this, tools = tools, step = step)
        records.audit(action = ENDED, outcome = outcome, account = session.account)
    }
}
