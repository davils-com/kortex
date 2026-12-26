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

import com.davils.kontinuity.core.CallRejectedException
import com.davils.kontinuity.core.InstanceName
import com.davils.kontinuity.core.ResilienceKind
import com.davils.kortex.addon.authservice.AuthMessage
import com.davils.kortex.addon.authservice.MailContent
import com.davils.kortex.addon.authservice.MailLinks
import com.davils.kortex.addon.authservice.MailTemplate
import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kourier.core.address.MailAddress
import com.davils.kourier.smtp.outcome.SmtpFailure
import com.davils.kourier.smtp.outcome.SmtpRecipientRejection
import com.davils.kourier.smtp.outcome.SmtpSendResult
import com.davils.kourier.smtp.protocol.SmtpReply
import com.davils.kourier.testing.smtp.RecordingSmtpClient
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain

private const val RECIPIENT: String = "miriam@example.org"
private const val PROOF: String = "abc-123"
private const val UNKNOWN_USER: Int = 550
private const val BUSY: Int = 450

private val sender: MailAddress = MailAddress(address = "no-reply@example.org", name = "Example")
private val links: MailLinks = MailLinks(
    verify = "https://{tenant}.example.org/verify#token={token}",
    reset = "https://example.org/reset#token={token}",
    invite = "https://example.org/invite#token={token}",
)

private fun messageOf(kind: MessageKind): AuthMessage = AuthMessage(
    kind = kind,
    tenant = "acme",
    tenantName = "Acme",
    recipient = RECIPIENT,
    token = SecretText.of(PROOF).takeIf { kind.hasToken },
)

private fun senderOf(client: RecordingSmtpClient, template: MailTemplate = PlainTemplate): MailSender =
    MailSender(client = client, from = sender, links = links, template = template)

class MailSenderTest : FunSpec({
    context("a mail to a user") {
        test("names the tenant and leads to the page with the token") {
            val pages = mapOf(
                MessageKind.VerifyAddress to "https://acme.example.org/verify#token=$PROOF",
                MessageKind.ResetPassword to "https://example.org/reset#token=$PROOF",
                MessageKind.Invitation to "https://example.org/invite#token=$PROOF",
            )
            MessageKind.entries.forEach { kind ->
                val client = RecordingSmtpClient()
                senderOf(client).send(messageOf(kind)) shouldBe MessageOutcome.Delivered
                val mail = client.mails.value.single()
                mail.to.map { address -> address.address } shouldBe listOf(RECIPIENT)
                mail.from shouldBe sender
                mail.subject shouldContain "Acme"
                val text = mail.text.orEmpty()
                text shouldContain (pages[kind] ?: "Acme")
                text.contains("https://") shouldBe kind.hasToken
            }
        }

        test("says what the application wants it to say") {
            val client = RecordingSmtpClient()
            val content = MailContent(subject = "Hallo", text = PROOF, html = "<p>")
            val template = MailTemplate { _, _ -> content }
            val _ = senderOf(client, template).send(messageOf(MessageKind.ResetPassword))
            val mail = client.mails.value.single()
            mail.subject shouldBe "Hallo"
            mail.html shouldBe "<p>"
            "$content" shouldNotContain PROOF
        }

        test("is given up only when its recipient will never take it") {
            val unknown = SmtpReply(UNKNOWN_USER, listOf("no such user"))
            val busy = SmtpReply(BUSY, listOf("busy"))
            val rejected = { reply: SmtpReply ->
                SmtpFailure.RecipientsRejected(listOf(SmtpRecipientRejection(MailAddress(RECIPIENT), reply)))
            }
            val server = InstanceName.of("mail")
            val refusing = object : CallRejectedException(server, ResilienceKind.CircuitBreaker, "Open") {}
            val outcomes = mapOf(
                SmtpSendResult.Rejected(failure = rejected(unknown), attempts = 1) to MessageOutcome.Refused,
                SmtpSendResult.Rejected(failure = rejected(busy), attempts = 1) to MessageOutcome.Later,
                SmtpSendResult.Rejected(SmtpFailure.MessageRejected(unknown), 1) to MessageOutcome.Refused,
                SmtpSendResult.Failed(SmtpFailure.TlsUnavailable, 1) to MessageOutcome.Later,
                SmtpSendResult.Closed to MessageOutcome.Later,
                SmtpSendResult.Refused(refusing) to MessageOutcome.Later,
            )
            outcomes.forEach { (result, outcome) ->
                val client = RecordingSmtpClient { result }
                senderOf(client).send(messageOf(MessageKind.NewDevice)) shouldBe outcome
            }
        }
    }

    context("a message that carries more than its kind needs") {
        test("leads nowhere") {
            val client = RecordingSmtpClient()
            val message = AuthMessage(
                kind = MessageKind.NewDevice,
                tenant = "acme",
                tenantName = "Acme",
                recipient = RECIPIENT,
                token = SecretText.of(PROOF),
            )
            senderOf(client).send(message) shouldBe MessageOutcome.Delivered
            val mail = client.mails.value.single()
            mail.text.orEmpty() shouldNotContain PROOF
        }
    }

    context("the links") {
        test("are secure pages that take the token") {
            links.all.all(MailLinks::isLink) shouldBe true
            val broken = listOf("http://a/#{token}", "https://a/", "https://a/ {token}", "https://a/\u0000{token}")
            broken.none(MailLinks::isLink) shouldBe true
        }
    }
})
