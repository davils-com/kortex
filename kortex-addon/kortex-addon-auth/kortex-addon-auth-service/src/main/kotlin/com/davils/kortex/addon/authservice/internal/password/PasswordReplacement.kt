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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.internal.account.Accounts
import com.davils.kortex.addon.authservice.internal.audit.Audit
import com.davils.kortex.addon.authservice.internal.audit.AuditEntry
import com.davils.kortex.addon.authservice.internal.login.Attempts
import com.davils.kortex.addon.authservice.internal.login.Step
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.message.Message
import com.davils.kortex.addon.authservice.internal.message.Messages
import com.davils.kortex.addon.authservice.internal.session.Devices
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleScope
import com.davils.kortex.addon.authservice.internal.throttle.Throttles
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlin.uuid.Uuid

internal class PasswordReplacement(
    private val transaction: Transaction,
    private val tools: Toolbox,
    private val step: Step,
    private val account: Uuid,
) {
    private val devices = Devices(transaction = transaction, tenant = step.tenant, account = account)

    suspend fun replace(password: StoredPassword, keep: Uuid?) {
        val accounts = Accounts(transaction, step.tenant)
        accounts.changePassword(account = account, password = password, at = step.at)
        Attempts(transaction, step.tenant).abandon(account)
        Tickets(transaction, step.tenant).revoke(account, TicketPurpose.Reset)
        val sessions = Sessions(transaction = transaction, tenant = step.tenant, rules = SessionRules())
        sessions.endAll(account = account, except = keep, at = step.at)
        devices.forget(except = step.device.takeIf { keep != null })
        val throttles = Throttles(transaction, step.tenant)
        throttles.refund(ThrottleScope.Network, step.subjects.network)
        throttles.forgive(ThrottleScope.Account, step.subjects.account)
        val message = accounts.email(account)?.let { address ->
            Message(kind = MessageKind.PasswordChanged, recipient = address)
        }
        val messages = Messages(transaction = transaction, tenant = step.tenant, tools = tools)
        message?.let { notice -> messages.enqueue(notice, step.at) }
        val outcome = "changed".takeIf { keep != null } ?: "reset"
        val entry = AuditEntry(
            action = "password.change",
            outcome = outcome,
            account = account,
            network = step.origin.network,
        )
        Audit(transaction = transaction, tenant = step.tenant, ids = tools.ids).add(entry, step.at)
    }

    suspend fun device(): SecretText {
        val token = tools.tokens.next()
        val digest = tools.tokens.digestOf(token)
        devices.remember(digest = digest, label = step.origin.device, at = step.at)
        return token
    }
}
