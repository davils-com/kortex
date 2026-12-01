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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.application.internal

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.knot.configuration.core.ConfigurationViolationCodes
import com.davils.knot.configuration.core.diagnostic.ConfigDiagnostic
import com.davils.knot.configuration.core.origin.ConfigScope
import com.davils.knot.configuration.store.ConfigStore
import com.davils.knot.configuration.store.Opening
import com.davils.knot.configuration.store.OpeningBuilder
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kortex.application.ProfileNames
import com.davils.kortex.configuration.Section

private const val LAYER: String = "layer-"
private const val PREFIX_SEPARATOR: String = "_"

internal class SectionLoader(
    private val store: ConfigStore,
    private val layout: Layout,
    private val profiles: List<String>,
    private val overrides: Overrides,
    private val findings: Findings,
) {
    private val isProduction: Boolean get() = ProfileNames.PRODUCTION in profiles

    suspend fun <M, B> open(section: Section<M, B>): Opened<M, B>? {
        val id = section.id
        return when (val opening = store.open(section.definition) { declare(id) }) {
            is Opening.Opened -> opened(section, opening)
            is Opening.Invalid -> null.also { diagnosed(id, opening.diagnostics) }
            is Opening.Corrupt -> null.also { diagnosed(id, opening.diagnostics) }
            is Opening.TooNew -> null.also { tooNew(id, opening) }
            is Opening.Unavailable -> null.also { unavailable(id, opening) }
        }
    }

    private fun <M, B> opened(section: Section<M, B>, opening: Opening.Opened<M>): Opened<M, B> {
        opening.warnings.forEach { warning -> findings.diagnostic(section.id, warning, isError = isRefused(warning)) }
        return Opened(section = section, config = opening.config, warnings = opening.warnings)
    }

    private fun diagnosed(id: String, diagnostics: List<ConfigDiagnostic>) {
        diagnostics.forEach { diagnostic -> findings.diagnostic(id, diagnostic) }
    }

    private fun tooNew(id: String, opening: Opening.TooNew) {
        val resource = SafeText.quoted(opening.resource)
        findings.error("/$id: $resource has version ${opening.stored}, newer than ${opening.supported}")
    }

    private fun unavailable(id: String, opening: Opening.Unavailable) {
        val resource = SafeText.quoted(opening.resource ?: Layout.FILE)
        findings.error("/$id: $resource cannot be read (${opening.failure})")
    }

    private fun OpeningBuilder.declare(id: String) {
        layout.configs.indices.forEach { index ->
            scope(ConfigScope("$LAYER$index"), "${Layout.CONFIG}$index://${Layout.FILE}") {
                at = JsonPointer.ROOT.child(id)
                isReadOnly = true
            }
        }
        profiles.forEach { profile -> profiles(profile) }
        environmentPrefix = environmentPrefixOf(id)
        overrides.of(id).forEach { (pointer, value) -> override(pointer, value) }
    }

    private fun isRefused(warning: ConfigDiagnostic): Boolean =
        isProduction && warning.code == ConfigurationViolationCodes.PLAINTEXT_SECRET

    companion object {
        fun environmentPrefixOf(id: String): String =
            ApplicationParameters.PREFIX + PREFIX_SEPARATOR + id.uppercase().replace(oldChar = '-', newChar = '_')
    }
}
