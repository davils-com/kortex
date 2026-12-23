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

import com.davils.kore.core.failure.isolated
import com.davils.kortex.example.ai.api.model.AiPiece
import com.davils.kortex.example.ai.api.model.AiQuestion
import com.davils.kortex.example.ai.api.operation.AiAnswerResponse
import com.davils.kortex.example.ai.api.server.AiAnswersService
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex

internal class AnswersApi(private val model: ModelProvider) : AiAnswersService {
    override suspend fun answer(body: AiQuestion): AiAnswerResponse {
        val answering = isolated { model.answer(body.text) }
        val pieces = answering.getOrNull() ?: return AiAnswerResponse.ServiceUnavailable(unavailable)
        return AiAnswerResponse.Ok(
            pieces.withIndex().map { (index, text) -> AiPiece(index = index, text = text) },
        )
    }
}
