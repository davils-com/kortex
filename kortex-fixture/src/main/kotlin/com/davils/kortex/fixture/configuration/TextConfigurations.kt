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

import com.davils.knot.configuration.core.ConfigDefinition
import com.davils.knot.configuration.core.document.ConfigDocuments
import com.davils.knot.configuration.core.document.DocumentParsing
import com.davils.knot.configuration.core.layer.ConfigLayer
import com.davils.knot.configuration.core.layer.LayerRole
import com.davils.knot.configuration.core.origin.ConfigOrigin
import com.davils.knot.configuration.core.origin.ConfigScope
import com.davils.knot.configuration.core.resolve.Resolution
import com.davils.knot.configuration.core.resolve.resolver
import com.davils.knot.configuration.core.secret.environmentSecrets
import com.davils.knot.environment.Environment

public const val CONFIGURATION_FILE: String = "service.yaml"

public suspend fun <M> ConfigDefinition<M>.resolutionOf(
    text: String,
    environment: Environment = Environment.EMPTY,
): Resolution<M> {
    val origin = ConfigOrigin.Document(name = CONFIGURATION_FILE, scope = ConfigScope.System)
    val parsing = ConfigDocuments.parse(this, origin, text)
    val document = checkNotNull((parsing as? DocumentParsing.Parsed)?.document) { "The text does not parse" }
    val layer = ConfigLayer(origin = origin, role = LayerRole.Root, content = document.content, document = document)
    val resolver = resolver { secrets(environmentSecrets(environment)) }
    return resolver.resolve(listOf(layer))
}

public suspend fun <M> ConfigDefinition<M>.valueOf(text: String, environment: Environment = Environment.EMPTY): M {
    val resolution = resolutionOf(text, environment)
    val resolved = checkNotNull(resolution as? Resolution.Resolved) { "The text does not resolve: $resolution" }
    return resolved.value
}

public fun yamlOf(vararg lines: String): String = lines.joinToString(separator = "\n")
