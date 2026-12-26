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

package com.davils.kortex.addon.authservice.internal.message

import com.davils.kortex.addon.authservice.AuthMessage
import com.davils.kortex.addon.authservice.MailLinks
import com.davils.kortex.addon.authservice.MailTemplate
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kortex.addon.authservice.MessageSender
import com.davils.kourier.core.address.MailAddress
import com.davils.kourier.smtp.SmtpClient
import com.davils.kourier.smtp.message.mail
import com.davils.kourier.smtp.outcome.SmtpFailure
import com.davils.kourier.smtp.outcome.SmtpSendResult

internal class MailSender(
    private val client: SmtpClient,
    private val from: MailAddress,
    private val links: MailLinks,
    private val template: MailTemplate,
) : MessageSender {
    override suspend fun send(message: AuthMessage): MessageOutcome {
        val content = template.write(message, linkOf(message))
        val mail = mail {
            from(address = from.address, name = from.name)
            to(message.recipient)
            subject = content.subject
            text = content.text
            html = content.html
            header(name = "Auto-Submitted", value = "auto-generated")
        }
        return when (val result = client.send(mail)) {
            is SmtpSendResult.Delivered -> MessageOutcome.Delivered
            is SmtpSendResult.Rejected -> outcomeOf(result.failure)
            is SmtpSendResult.Failed -> outcomeOf(result.failure)
            is SmtpSendResult.Refused, SmtpSendResult.Closed -> MessageOutcome.Later
        }
    }

    private fun linkOf(message: AuthMessage): String? {
        val token = message.token
        val page = links.of(message.kind)
        if (token == null || page == null) return null
        val own = page.replace(oldValue = MailLinks.TENANT, newValue = message.tenant)
        return own.replace(oldValue = MailLinks.TOKEN, newValue = token.reveal { text -> text.concatToString() })
    }

    private fun outcomeOf(failure: SmtpFailure): MessageOutcome {
        val isAboutMail = failure is SmtpFailure.RecipientsRejected || failure is SmtpFailure.MessageRejected
        val isFinal = isAboutMail && !failure.isTransient
        return MessageOutcome.Refused.takeIf { isFinal } ?: MessageOutcome.Later
    }
}
