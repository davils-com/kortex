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

package com.davils.kortex.example.operator

import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.kortex.example.ai.api.model.AiPiece
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull

private val successes: IntRange = 200..299

internal suspend fun Notes.answer(events: Flow<StreamEvent<AiPiece>>) {
    val pieces = mutableListOf<String>()
    val end = events.firstOrNull { event ->
        val piece = (event as? StreamEvent.Item)?.value
        piece?.let { found -> pieces += found.text }
        piece == null
    }
    val text = pieces.joinToString(separator = " ")
    if (pieces.isEmpty()) return refuse("no answer")
    if (isRegular(end)) return note(text)
    refuse("the answer broke off and is incomplete: $text")
}

private fun isRegular(end: StreamEvent<AiPiece>?): Boolean {
    val exchange = (end as? StreamEvent.Ended)?.exchange
    return (exchange as? Exchange.Answered)?.status in successes
}
