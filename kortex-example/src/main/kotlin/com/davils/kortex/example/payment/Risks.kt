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

package com.davils.kortex.example.payment

import com.davils.kortex.example.ai.api.client.AiAssessmentsClient
import com.davils.kortex.example.ai.api.model.AiAssessmentRequest
import com.davils.kortex.example.ai.api.model.AiVerdict
import com.davils.kortex.example.ai.api.operation.AiAssessResult
import com.davils.kortex.example.payment.api.model.PaymentOrder

internal fun interface Risks {
    suspend fun of(order: PaymentOrder): Risk
}

internal fun assessedBy(client: AiAssessmentsClient): Risks = Risks { order ->
    val request = AiAssessmentRequest(
        amount = order.amount,
        currency = order.currency,
        debtor = order.debtor,
        creditor = order.creditor,
    )
    val verdict = (client.assess(request) as? AiAssessResult.Ok)?.run { body.verdict }
    verdicts[verdict] ?: Risk.Unknown
}

private val verdicts: Map<AiVerdict, Risk> =
    mapOf(AiVerdict.ACCEPT to Risk.Accepted, AiVerdict.REJECT to Risk.Rejected)
