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

import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.diagnostic.ConfigLocation

private const val LOCATED: String = "config:"
private const val ARROW: String = " -> "
private const val SET: String = "--set"
private const val FRAGMENT: Char = '#'
private const val LINKED: String = "; Kubernetes sets such a variable in every pod for a service of that name"

internal class Origins(
    private val files: ConfigFiles,
    private val variables: Variables,
    private val overrides: Overrides,
) {
    fun sourcesOf(section: String): List<String> =
        variables.of(section) + listOf(SET).filter { overrides.of(section).isNotEmpty() }

    fun syntaxPlaceOf(resource: String): String = LOCATED + files.of(resource).syntaxPlace

    fun placeOf(section: String, diagnostic: ConfigDiagnostic): String {
        val pointer = diagnostic.pointer
        val place = "/$section${pointer.text}"
        val source = sourceOf(section, diagnostic)
        return overrides.unshownPlaceOf(section, pointer) ?: listOfNotNull(source, place).joinToString(ARROW)
    }

    private fun locatedOf(location: ConfigLocation, tokens: List<String>): String {
        val file = files.of(location.source.substringBefore(FRAGMENT))
        return LOCATED + file.placeOf(tokens)
    }

    private fun shownOf(variable: String): String {
        val isLinked = variables.isServiceLink(variable)
        return variable + LINKED.takeIf { isLinked }.orEmpty()
    }

    private fun sourceOf(section: String, diagnostic: ConfigDiagnostic): String? {
        val pointer = diagnostic.pointer
        val located = diagnostic.location?.let { location -> locatedOf(location, listOf(section) + pointer.tokens) }
        val isSet = pointer in overrides.of(section)
        val variable = variables.sourceOf(section, pointer)?.let(::shownOf)
        val given = SET.takeIf { isSet } ?: variable
        return located ?: given
    }
}
