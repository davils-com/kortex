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
import com.davils.kortex.addon.authservice.MailContent
import com.davils.kortex.addon.authservice.MailTemplate
import com.davils.kortex.addon.authservice.MessageKind

private const val NAME: String = "{name}"
private const val PAGE: String = "{page}"

internal object PlainTemplate : MailTemplate {
    private val contents: Map<MessageKind, MailContent> = mapOf(
        MessageKind.VerifyAddress to MailContent(
            subject = "Confirm your address for $NAME",
            text = paragraphs(
                "Somebody registered at $NAME with this address. If it was you, confirm it here:",
                PAGE,
                "If it was not you, ignore this message.",
            ),
        ),
        MessageKind.AlreadyRegistered to MailContent(
            subject = "You already have an account at $NAME",
            text = paragraphs(
                "Somebody tried to register at $NAME with this address, which already has an account.",
                "If it was you, sign in or ask for a new password. If it was not you, ignore this message.",
            ),
        ),
        MessageKind.ResetPassword to MailContent(
            subject = "Your new password for $NAME",
            text = paragraphs(
                "Somebody asked for a new password for your account at $NAME. If it was you, set it here:",
                PAGE,
                "If it was not you, ignore this message; your password stays as it is.",
            ),
        ),
        MessageKind.PasswordChanged to noticeOf("Your password for $NAME was changed."),
        MessageKind.NewDevice to noticeOf("A new device signed in to your account at $NAME."),
        MessageKind.FactorAdded to noticeOf("A second factor was added to your account at $NAME."),
        MessageKind.FactorRemoved to noticeOf("A second factor was removed from your account at $NAME."),
        MessageKind.Invitation to MailContent(
            subject = "Your invitation to $NAME",
            text = paragraphs(
                "You are invited to $NAME. Create your account here:",
                PAGE,
            ),
        ),
    )

    override suspend fun write(message: AuthMessage, link: String?): MailContent {
        val content = contents.getValue(message.kind)
        val text = content.text.replace(oldValue = PAGE, newValue = link.orEmpty())
        return MailContent(
            subject = content.subject.replace(oldValue = NAME, newValue = message.tenantName),
            text = text.replace(oldValue = NAME, newValue = message.tenantName),
        )
    }

    private fun noticeOf(fact: String): MailContent = MailContent(
        subject = "Security notice from $NAME",
        text = paragraphs(fact, "If this was not you, change your password now and tell your administrator."),
    )

    private fun paragraphs(vararg texts: String): String = texts.joinToString("\n\n")
}
