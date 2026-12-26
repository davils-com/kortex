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

package com.davils.kortex.fixture.configuration

import com.davils.kaddon.core.HostBuilder
import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.testing.withTestService
import kotlinx.serialization.KSerializer

public class StartCheck<M, B>(
    private val section: Section<M, B>,
    private val serializer: KSerializer<M>,
    private val materials: Materials,
    private val install: HostBuilder.(Configured<B>) -> Unit,
) {
    public suspend fun accepts(text: String): Unit = agree(text, isAccepted = true)

    public suspend fun refuses(text: String): Unit = agree(text, isAccepted = false)

    public suspend fun differences(accepted: List<String>, refused: List<String>): List<String> {
        val expected = accepted.map { text -> text to true } + refused.map { text -> text to false }
        return expected.mapNotNull { (text, isAccepted) ->
            val failure = attempted { agree(text, isAccepted) }.exceptionOrNull()
            failure?.message
        }
    }

    private suspend fun agree(text: String, isAccepted: Boolean) {
        val isChecked = section.definition.resolutionOf(text) is Resolution.Resolved
        check(isChecked == isAccepted) { "The check of the model answers $isChecked for $text" }
        val isStarted = isStarting(text)
        check(isStarted == isAccepted) { "The start answers $isStarted for $text" }
    }

    private suspend fun isStarting(text: String): Boolean {
        val model = yamlFormat { isDefaultEncoded = false }.decodeFromString(serializer, text)
        val outcome = attempted { section.prepare(model, materials) }.getOrNull() as? Outcome.Success ?: return false
        val prepared = outcome.value
        val started = attempted { withTestService(configure = { kaddon { install(prepared) } }) { } }
        return started.isSuccess
    }
}
