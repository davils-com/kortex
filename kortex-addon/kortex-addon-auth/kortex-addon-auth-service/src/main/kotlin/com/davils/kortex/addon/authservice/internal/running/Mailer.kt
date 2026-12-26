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

package com.davils.kortex.addon.authservice.internal.running

import com.davils.kaddon.core.addon.AddonContext
import com.davils.konnect.core.port.Port
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.authservice.AuthMessage
import com.davils.kortex.addon.authservice.MailEncryption
import com.davils.kortex.addon.authservice.MailTemplate
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kortex.addon.authservice.MessageSender
import com.davils.kortex.addon.authservice.internal.message.MailSender
import com.davils.kourier.core.address.MailAddress
import com.davils.kourier.core.auth.MailCredentials
import com.davils.kourier.core.security.MailSecurity
import com.davils.kourier.smtp.SmtpClient
import com.davils.kourier.smtp.builder.SmtpServerBuilder
import com.davils.kourier.smtp.smtpClient
import com.davils.krypt.core.SecretText
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class Mailer(
    private val mailing: Mailing,
    private val template: MailTemplate,
    private val context: AddonContext,
) : MessageSender {
    private val lock: Mutex = Mutex()
    private var open: Pair<SecretText?, SmtpClient>? = null

    override suspend fun send(message: AuthMessage): MessageOutcome {
        val from = MailAddress(address = mailing.model.sender, name = mailing.model.senderName)
        val sender = MailSender(client = client(), from = from, links = mailing.model.links, template = template)
        return sender.send(message)
    }

    private suspend fun client(): SmtpClient = lock.withLock {
        val file = mailing.model.passwordFile
        val read = file?.let { name -> mailing.materials.secret(name).getOrNull() }
        clientOf(open, read)
    }

    private suspend fun clientOf(current: Pair<SecretText?, SmtpClient>?, read: SecretText?): SmtpClient {
        val isKept = current != null && (read == null || read == current.first)
        if (isKept) return current.second
        return renewed(read, current?.second)
    }

    private suspend fun renewed(password: SecretText?, former: SmtpClient?): SmtpClient {
        val client = clientOf(password)
        open = password to client
        former?.close()
        return client
    }

    private fun clientOf(password: SecretText?): SmtpClient = smtpClient(context.scope) {
        server { described() }
        credentials = password?.let { secret -> MailCredentials.Password(mailing.model.user.orEmpty(), secret) }
        meters = context.meters
        events = context.events
        tracer = context.tracer
        logger = context.logger
        failures = context.failures
        dispatcher = context.dispatcher
        timeSource = context.timeSource
        clock = context.clock
        entropy = context.entropy
    }

    private fun SmtpServerBuilder.described() {
        val model = mailing.model
        host = model.host
        port = Port(model.port)
        heloName = model.heloName
        tls = mailing.tls
        security = when (model.encryption) {
            MailEncryption.StartTls -> MailSecurity.StartTls
            MailEncryption.Implicit -> MailSecurity.Implicit
            MailEncryption.Off -> MailSecurity.None
        }
    }
}
