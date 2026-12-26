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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authservice.AuthEvent
import com.davils.kortex.addon.authservice.AuthMessage
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kortex.addon.authservice.MessageSender
import com.davils.kortex.addon.authservice.internal.message.MessageSignals
import com.davils.kortex.core.extension.HeldEvents
import java.util.concurrent.ConcurrentLinkedQueue

internal class Post(var outcome: () -> MessageOutcome = { MessageOutcome.Delivered }) : MessageSender {
    val sent: ConcurrentLinkedQueue<AuthMessage> = ConcurrentLinkedQueue()
    val signals: MessageSignals = MessageSignals(HeldEvents(AuthEvent.TOPIC))

    override suspend fun send(message: AuthMessage): MessageOutcome {
        sent += message
        return outcome()
    }
}
