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

package com.davils.kortex.example.ai

import com.davils.kortex.example.ai.api.model.AiAssessment
import com.davils.kortex.example.ai.api.model.AiAssessmentRequest
import com.davils.kortex.example.ai.api.model.AiQuestion
import com.davils.kortex.example.ai.api.model.AiVerdict
import com.davils.kortex.example.ai.api.operation.AiAnswerResponse
import com.davils.kortex.example.ai.api.operation.AiAssessResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.toList

private const val HIGHEST: Int = 100
private const val LAST_ACCEPTED: Long = 799_999L
private const val FIRST_REJECTED: Long = 800_000L

private fun requestOf(amount: Long, creditor: String = "DE-CREDITOR"): AiAssessmentRequest =
    AiAssessmentRequest(amount = amount, currency = "EUR", debtor = "DE-DEBTOR", creditor = creditor)

class LocalModelTest : FunSpec({
    context("the assessment of a payment") {
        test("accepts it up to a score of 79 and rejects it above") {
            LocalModel.assess(requestOf(amount = 1L)).verdict shouldBe AiVerdict.ACCEPT
            LocalModel.assess(requestOf(amount = LAST_ACCEPTED)).verdict shouldBe AiVerdict.ACCEPT
            LocalModel.assess(requestOf(amount = FIRST_REJECTED)).verdict shouldBe AiVerdict.REJECT
            LocalModel.assess(requestOf(amount = Long.MAX_VALUE)).score shouldBe HIGHEST
        }

        test("rejects a payment to its own debtor") {
            LocalModel.assess(requestOf(amount = 1L, creditor = "DE-DEBTOR")).verdict shouldBe AiVerdict.REJECT
        }
    }

    context("the api of the agent") {
        test("streams an answer in numbered pieces") {
            val answer = AnswersApi(LocalModel).answer(AiQuestion("how  are you"))
            val pieces = answer.shouldBeInstanceOf<AiAnswerResponse.Ok>().items.toList()
            pieces.map { piece -> piece.index } shouldBe pieces.indices.toList()
            pieces.joinToString(separator = " ") { piece -> piece.text } shouldBe
                "This model follows rules and only counts: your question has 3 words."
        }

        test("is unavailable when the model fails, and says nothing about why") {
            val broken = object : ModelProvider {
                override suspend fun assess(payment: AiAssessmentRequest): AiAssessment = error("no model")

                override fun answer(question: String): Flow<String> = error("no model")
            }
            val assessed = AssessmentsApi(broken).assess(requestOf(amount = 1L))
            assessed shouldBe AiAssessResponse.ServiceUnavailable(unavailable)
            AnswersApi(broken).answer(AiQuestion("why")) shouldBe AiAnswerResponse.ServiceUnavailable(unavailable)
        }
    }
})
