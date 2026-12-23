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
import com.davils.kortex.example.ai.api.model.AiVerdict
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow

private const val NAME: String = "local-rules-1"
private const val AMOUNT_PER_POINT: Long = 10_000L
private const val MAX_SCORE: Long = 100L
private const val HIGHEST_ACCEPTED: Int = 79

internal object LocalModel : ModelProvider {
    override suspend fun assess(payment: AiAssessmentRequest): AiAssessment {
        val points = payment.amount / AMOUNT_PER_POINT
        val score = points.coerceAtMost(MAX_SCORE).toInt()
        val isAccepted = score <= HIGHEST_ACCEPTED && payment.debtor != payment.creditor
        val verdict = AiVerdict.ACCEPT.takeIf { isAccepted } ?: AiVerdict.REJECT
        return AiAssessment(verdict = verdict, score = score, model = NAME)
    }

    override fun answer(question: String): Flow<String> {
        val words = question.split(' ').filter(String::isNotBlank)
        val answer = "This model follows rules and only counts: your question has ${words.size} words."
        return answer.split(' ').asFlow()
    }
}
