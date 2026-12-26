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
import com.davils.kortex.addon.authservice.AuthEvent
import com.davils.kortex.addon.authservice.MessageOutcome
import com.davils.kortex.core.extension.HeldEvents
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate

internal class MessageSignals(private val announced: HeldEvents<AuthEvent>) {
    private val failures: MutableStateFlow<Int> = MutableStateFlow(0)

    val isTroubled: Boolean get() = failures.value >= TROUBLED

    fun sent(kind: String, outcome: MessageOutcome) {
        val isLate = outcome == MessageOutcome.Later
        val before = failures.getAndUpdate { count -> (count + 1).coerceAtMost(TROUBLED).takeIf { isLate } ?: 0 }
        val isFirst = isLate && before == TROUBLED - 1
        if (isFirst) announced.send(AuthEvent.MessagesDelayed(kind))
    }

    fun dropped(kind: String) {
        announced.send(AuthEvent.MessageDropped(kind))
    }

    private companion object {
        private const val TROUBLED: Int = 3
    }
}
