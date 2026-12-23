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

import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.kortex.example.AI
import com.davils.kortex.example.PAYMENT
import com.davils.kortex.example.ai.api.client.AiAnswersClient
import com.davils.kortex.example.ai.api.model.AiPiece
import com.davils.kortex.example.ai.api.model.AiQuestion
import com.davils.kortex.example.payment.api.client.PaymentPaymentsClient
import com.davils.kortex.example.payment.api.model.PaymentOrder
import com.davils.kortex.example.payment.api.operation.PaymentBookResult
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.flow.toList

private const val DEBTOR: String = "DE02100100109307118603"
private const val CREDITOR: String = "DE91100000000123456789"

internal suspend fun book(mesh: Mesh, words: List<String>) {
    val key = words.firstOrNull().orEmpty()
    val amount = words.getOrNull(1)?.toLongOrNull() ?: return mesh.notes.refuse(
        "book needs a key and an amount in cents",
    )
    val order = PaymentOrder(amount = amount, currency = "EUR", debtor = DEBTOR, creditor = CREDITOR)
    val result = PaymentPaymentsClient(mesh.api(PAYMENT)).book(key, order)
    val booking = (result as? PaymentBookResult.Ok)?.body
    booking?.let { booked -> mesh.notes.note("$key booked as ${booked.entry} at ${booked.bookedAt}") }
    booking ?: mesh.notes.refuse("$key not booked: ${result.javaClass.simpleName}")
}

internal suspend fun ask(mesh: Mesh, words: List<String>) {
    val question = words.joinToString(separator = " ")
    val events = AiAnswersClient(mesh.api(AI)).answerStream(AiQuestion(question))
    val items = events.takeWhile { event -> event is StreamEvent.Item }.filterIsInstance<StreamEvent.Item<AiPiece>>()
    val answer = items.map { item -> item.value.text }.toList()
    if (answer.isEmpty()) return mesh.notes.refuse("no answer")
    mesh.notes.note(answer.joinToString(separator = " "))
}
