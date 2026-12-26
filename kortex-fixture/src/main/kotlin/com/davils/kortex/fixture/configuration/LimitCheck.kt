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

import com.davils.kaml.serialization.yamlFormat
import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.core.configuration.Section
import kotlinx.serialization.KSerializer

public class LimitCheck<M, B : ValidatingBuilder<*>>(
    private val section: Section<M, B>,
    private val serializer: KSerializer<M>,
    private val materials: Materials,
    private val builder: () -> B,
) {
    public suspend fun accepts(text: String): Unit = agree(text, isAccepted = true)

    public suspend fun refuses(text: String): Unit = agree(text, isAccepted = false)

    private suspend fun agree(text: String, isAccepted: Boolean) {
        val isChecked = section.definition.resolutionOf(text) is Resolution.Resolved
        check(isChecked == isAccepted) { "The check of the model answers $isChecked for $text" }
        val isStarted = isStarting(text)
        check(isStarted == isAccepted) { "The start answers $isStarted for $text" }
    }

    private suspend fun isStarting(text: String): Boolean {
        val model = yamlFormat { isDefaultEncoded = false }.decodeFromString(serializer, text)
        val prepared = section.prepare(model, materials) as? Outcome.Success ?: return false
        val built = builder()
        prepared.value.applyTo(built)
        return built.validate().errors.isEmpty()
    }
}
