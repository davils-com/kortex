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

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kapi.runtime.server.mount
import com.davils.kortex.example.AI
import com.davils.kortex.example.agent.AgentRole
import com.davils.kortex.example.ai.api.server.AiAnswersRoutes
import com.davils.kortex.example.ai.api.server.AiAssessmentsRoutes
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.RouteContribution
import com.davils.kortex.network.server.Routes
import com.davils.kortex.network.server.Server

internal fun aiRole(model: ModelProvider = LocalModel): AgentRole = AgentRole(AI) { install(ai(model)) }

internal fun ai(model: ModelProvider): Addon<UnconfiguredBuilder, Unconfigured, ModelProvider> =
    createAddon(id = "com.davils.kortex.example.ai") {
        requires(Server)
        extend(
            Routes,
            RouteContribution(setOf(Exposure.Mesh)) {
                mount(AiAssessmentsRoutes(AssessmentsApi(model)))
                mount(AiAnswersRoutes(AnswersApi(model)))
            },
        )
        start { model }
    }
