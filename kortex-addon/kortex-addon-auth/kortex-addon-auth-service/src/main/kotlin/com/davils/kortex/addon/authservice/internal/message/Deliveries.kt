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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authservice.internal.message

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.outcome.map
import com.davils.kortex.addon.authservice.AuthMessage
import com.davils.kortex.addon.authservice.MessageKind
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kortex.addon.authservice.MessageSender
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.store.TenantDatabase
import com.davils.kostgres.core.failure.DatabaseFailure
import com.davils.krypt.core.SecretText
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.decodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val BATCH: Int = 20
private const val DOUBLINGS: Int = 6
private val TIMEOUT: Duration = 1.minutes
private val LEASE: Duration = 2.minutes
private val FIRST_PAUSE: Duration = 10.seconds
private val PATIENCE: Duration = 24.hours

internal class Deliveries(
    private val database: TenantDatabase,
    private val tools: Toolbox,
    private val sender: MessageSender,
    private val signals: MessageSignals,
) {
    suspend fun deliverAll(): Outcome<Int, DatabaseFailure> {
        var delivered = deliver()
        while (delivered.getOrNull() == BATCH) delivered = deliver()
        return delivered
    }

    suspend fun deliver(): Outcome<Int, DatabaseFailure> {
        val taken = database.across { MessageQueue(this).take(limit = BATCH, at = tools.clock.now(), lease = LEASE) }
        return taken.map { messages -> delivered(messages).size }
    }

    private suspend fun delivered(messages: List<QueuedMessage>): List<Unit> = coroutineScope {
        messages.map { message -> async { deliver(message) } }.awaitAll()
    }

    private suspend fun deliver(message: QueuedMessage) {
        val sent = outcomeOf(message)
        val isPatient = tools.clock.now() - message.createdAt < PATIENCE
        val outcome = MessageOutcome.Refused.takeIf { sent == MessageOutcome.Later && !isPatient } ?: sent
        signals.sent(message.kind, sent)
        val kept = database.across {
            val queue = MessageQueue(this)
            when (outcome) {
                MessageOutcome.Later -> queue.postpone(message, tools.clock.now() + pause(message.attempts))
                MessageOutcome.Delivered, MessageOutcome.Refused -> queue.remove(message)
            }
        }
        val isDropped = kept is Outcome.Success && outcome == MessageOutcome.Refused
        if (isDropped) signals.dropped(message.kind)
    }

    private suspend fun outcomeOf(message: QueuedMessage): MessageOutcome {
        val opened = opened(message) ?: return MessageOutcome.Refused
        return send(opened)
    }

    private fun pause(attempts: Int): Duration = FIRST_PAUSE * (1 shl attempts.coerceAtMost(DOUBLINGS))

    private suspend fun send(message: AuthMessage): MessageOutcome {
        val sent = withTimeoutOrNull(TIMEOUT) { attempted { sender.send(message) }.getOrNull() }
        return sent ?: MessageOutcome.Later
    }

    private suspend fun opened(message: QueuedMessage): AuthMessage? {
        val purpose = Messages.purpose(tenant = message.tenant, id = message.id)
        val opened = tools.sealing.open(message.sealed, purpose)
        val content = opened.getOrNull()?.let(::read)
        val kind = MessageKind.entries.find { found -> found.stored == message.kind }
        if (content == null || kind == null) return null
        val token = content.getValue("token").jsonPrimitive.contentOrNull
        return AuthMessage(
            kind = kind,
            tenant = message.slug,
            tenantName = message.name,
            recipient = content.getValue("recipient").jsonPrimitive.content,
            token = token?.let { text -> SecretText.of(text) },
        )
    }

    private fun read(content: ByteString): JsonObject = Json.parseToJsonElement(content.decodeToString()).jsonObject
}
