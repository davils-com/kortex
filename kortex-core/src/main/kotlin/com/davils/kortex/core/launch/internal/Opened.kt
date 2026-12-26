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

package com.davils.kortex.core.launch.internal

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.secret.Secret
import com.davils.konfig.store.Config
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.internal.SecretWalk

internal class Opened<M, B>(val section: Section<M, B>, val config: Config<M>, val warnings: List<ConfigDiagnostic>) {
    val id: String get() = section.id

    val isPlaintext: Boolean get() = section.isPlaintext(config.value.value)

    val text: String get() = config.inspect().text

    val secrets: Map<JsonPointer, Secret>
        get() = SecretWalk.secretsOf(section.definition.serializer, config.value.value)

    suspend fun prepared(materials: Materials): Outcome<Configured<B>, SectionFailure> =
        section.prepare(config.value.value, materials)
}
