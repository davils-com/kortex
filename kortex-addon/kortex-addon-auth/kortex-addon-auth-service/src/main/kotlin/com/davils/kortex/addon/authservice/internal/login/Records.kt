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

package com.davils.kortex.addon.authservice.internal.login

import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.audit.Audit
import com.davils.kortex.addon.authservice.internal.audit.AuditEntry
import com.davils.kortex.addon.authservice.internal.message.Message
import com.davils.kortex.addon.authservice.internal.message.Messages
import com.davils.kostgres.core.transaction.Transaction
import kotlin.uuid.Uuid

internal class Records(private val transaction: Transaction, private val tools: Toolbox, private val step: Step) {
    suspend fun audit(action: String, outcome: String, account: Uuid?, details: Map<String, String> = emptyMap()) {
        val entry = AuditEntry(
            action = action,
            outcome = outcome,
            account = account,
            network = step.origin.network,
            details = details,
        )
        Audit(transaction = transaction, tenant = step.tenant, ids = tools.ids).add(entry, step.at)
    }

    suspend fun notify(account: Uuid, kind: MessageKind) {
        val address = Accounts(transaction, step.tenant).email(account) ?: return
        val messages = Messages(transaction = transaction, tenant = step.tenant, tools = tools)
        messages.enqueue(Message(kind = kind, recipient = address), step.at)
    }
}
