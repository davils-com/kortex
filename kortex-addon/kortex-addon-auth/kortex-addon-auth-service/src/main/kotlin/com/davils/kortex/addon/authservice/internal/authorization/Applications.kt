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

package com.davils.kortex.addon.authservice.internal.authorization

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authservice.internal.grant.Grants
import com.davils.kortex.addon.authservice.internal.login.Guard
import com.davils.kortex.addon.authservice.internal.login.Origin
import com.davils.kortex.addon.authservice.internal.login.Records
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import kotlin.uuid.Uuid

private const val REMOVED: String = "client.remove"

internal class Applications(
    private val owner: Uuid,
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val guard: Guard,
) {
    suspend fun list(account: Uuid): Outcome<List<Application>, DatabaseFailure> = database.read(owner) {
        Consents(transaction = this, tenant = owner, account = account).applications(tools.clock.now())
    }

    suspend fun remove(session: Session, client: String, origin: Origin): Outcome<Boolean, DatabaseFailure> =
        database.write(owner) {
            val account = session.account
            val isWithdrawn = Consents(transaction = this, tenant = owner, account = account).withdraw(client)
            val isEnded = Grants(this, owner).endOfClient(client = client, account = account, at = tools.clock.now())
            val isRemoved = isWithdrawn || isEnded
            if (isRemoved) {
                val step = guard.step(transaction = this, tenant = owner, account = "$account", origin = origin)
                val records = Records(transaction = this, tools = tools, step = step)
                val details = mapOf("client" to client)
                records.audit(action = REMOVED, outcome = "removed", account = account, details = details)
            }
            isRemoved
        }
}
