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

import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.stream.StreamEvent
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kortex.core.launch.LaunchExit
import com.davils.kortex.example.RoleExit
import com.davils.kortex.example.ai.api.model.AiPiece
import com.davils.kortex.example.payment.api.model.PaymentError
import com.davils.kortex.example.payment.api.operation.PaymentBookResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.flow.asFlow
import kotlinx.io.bytestring.ByteString

private const val OK: Int = 200
private const val KEY: String = "order-0001"

private val pieces: List<StreamEvent<AiPiece>> = listOf("Do", "NOT").mapIndexed { index, text ->
    StreamEvent.Item(AiPiece(index = index, text = text))
}

private val regular: StreamEvent<AiPiece> =
    StreamEvent.Ended(Exchange.Answered(status = OK, headers = Headers.Empty, content = ByteString()))

private suspend fun exitOf(ending: List<StreamEvent<AiPiece>>): RoleExit {
    val notes = Notes()
    notes.answer((pieces + ending).asFlow())
    return notes.exit(RoleExit(code = LaunchExit.SUCCESS))
}

class AnswersTest : FunSpec({
    context("the answer of an ai agent") {
        test("is printed when the stream ended regularly") {
            val exit = exitOf(listOf(regular))
            exit.output shouldBe "Do NOT\n"
            exit.errors shouldBe ""
        }

        test("is refused as incomplete when the stream broke or held an unreadable piece") {
            val broken = StreamEvent.Ended(Exchange.Failed(CallFailure.TimedOut))
            listOf(broken, StreamEvent.Malformed("unreadable")).forEach { end ->
                val exit = exitOf(listOf(end, regular))
                exit.code shouldBe RoleExit.REFUSED
                exit.output shouldBe ""
                exit.errors shouldContain "incomplete: Do NOT"
            }
        }
    }

    context("the result of a booking") {
        test("says that a payment may be booked when nobody knows") {
            val undecided = PaymentError(code = "undecided", message = "Whether the payment was booked is not known")
            val unresolved = PaymentError(code = "unresolved", message = "An earlier attempt ended without an answer")
            val foreign = PaymentError(code = "conflict", message = "The key belongs to another payment")
            val results = listOf(
                PaymentBookResult.ServiceUnavailable(body = undecided, headers = Headers.Empty) to "is not known",
                PaymentBookResult.Failed(CallFailure.TimedOut) to "may be booked",
                PaymentBookResult.Conflict(body = unresolved, headers = Headers.Empty) to "do not repeat it",
                PaymentBookResult.Conflict(body = foreign, headers = Headers.Empty) to "not booked, The key",
            )
            results.forEach { (result, text) ->
                val notes = Notes()
                notes.booking(KEY, result)
                val exit = notes.exit(RoleExit(code = LaunchExit.SUCCESS))
                exit.code shouldBe RoleExit.REFUSED
                exit.errors shouldContain text
            }
        }
    }
})
