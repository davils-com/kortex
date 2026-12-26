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
import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.session.Devices
import com.davils.kortex.addon.authservice.internal.session.Session
import com.davils.kortex.addon.authservice.internal.session.Sessions
import com.davils.kostgres.core.transaction.Transaction
import com.davils.krypt.core.SecretText
import kotlin.uuid.Uuid

internal class SignIns(private val tools: Toolbox, private val rules: LoginRules, private val guard: Guard) {
    suspend fun signIn(
        transaction: Transaction,
        step: Step,
        account: Uuid,
        methods: Set<Method>,
    ): LoginResult.SignedIn {
        val token = tools.tokens.next()
        val session = Session(
            id = tools.ids.next(),
            account = account,
            assurance = Method.assurance(methods),
            methods = methods,
            authenticatedAt = step.at,
            expiresAt = step.at + rules.session.longest,
        )
        val digest = tools.tokens.digestOf(token)
        val sessions = Sessions(transaction = transaction, tenant = step.tenant, rules = rules.session)
        sessions.open(session = session, digest = digest, device = step.origin.device)
        guard.forgive(transaction, step)
        val device = account.takeIf { step.device == null }?.let { owner -> remembered(transaction, step, owner) }
        return LoginResult.SignedIn(session = session, token = token, device = device)
    }

    private suspend fun remembered(transaction: Transaction, step: Step, account: Uuid): SecretText {
        val token = tools.tokens.next()
        val digest = tools.tokens.digestOf(token)
        val devices = Devices(transaction = transaction, tenant = step.tenant, account = account)
        val isAnother = devices.isAnyKnown()
        devices.remember(digest = digest, label = step.origin.device, at = step.at)
        val records = Records(transaction = transaction, tools = tools, step = step)
        if (isAnother) records.notify(account, MessageKind.NewDevice)
        return token
    }
}
