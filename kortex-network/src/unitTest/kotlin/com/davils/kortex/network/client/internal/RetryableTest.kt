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

package com.davils.kortex.network.client.internal

import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.core.response.Headers
import com.davils.kapi.runtime.core.response.headersOf
import com.davils.kortex.core.Rejection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString

private const val TOO_MANY: Int = 429
private const val SERVER_ERROR: Int = 500
private const val UNAVAILABLE: Int = 503
private const val GATEWAY_TIMEOUT: Int = 504

private fun answerOf(status: Int, rejection: String? = null): Exchange.Answered {
    val headers = rejection?.let { token -> headersOf(mapOf(Rejection.HEADER to listOf(token))) } ?: Headers.Empty
    return Exchange.Answered(status = status, headers = headers, content = ByteString())
}

class RetryableTest : FunSpec({
    context("a refusal") {
        test("is an answer 429 or 503 or one that names a reason of Kortex") {
            isRefusal(answerOf(TOO_MANY)) shouldBe true
            isRefusal(answerOf(UNAVAILABLE)) shouldBe true
            isRefusal(answerOf(GATEWAY_TIMEOUT, Rejection.Deadline.token)) shouldBe true
            isRefusal(answerOf(SERVER_ERROR)) shouldBe false
            isRefusal(answerOf(GATEWAY_TIMEOUT)) shouldBe false
        }
    }

    context("an answer that proves no handler saw the call") {
        test("is a refusal for overload or drain and nothing else") {
            isUnserved(answerOf(UNAVAILABLE, Rejection.Overload.token)) shouldBe true
            isUnserved(answerOf(UNAVAILABLE, Rejection.Drain.token)) shouldBe true
            isUnserved(answerOf(GATEWAY_TIMEOUT, Rejection.Deadline.token)) shouldBe false
            isUnserved(answerOf(UNAVAILABLE)) shouldBe false
        }
    }

    context("the reason of a refusal") {
        test("is read only from an answer and only when it is known") {
            rejectionOf(answerOf(UNAVAILABLE, "overload")) shouldBe Rejection.Overload
            rejectionOf(answerOf(UNAVAILABLE, "elsewhere")) shouldBe null
            rejectionOf(answerOf(UNAVAILABLE)) shouldBe null
            rejectionOf(Exchange.Failed(CallFailure.TimedOut)) shouldBe null
        }
    }
})
