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

package com.davils.kortex.core.launch.internal

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.path.Path
import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.core.origin.ConfigScope
import com.davils.konfig.store.ConfigStore
import com.davils.konfig.store.Opening
import com.davils.konfig.store.OpeningBuilder
import com.davils.konfig.store.storage.StorageFailure
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.launch.ProfileNames

private const val LAYER: String = "layer-"
private const val PROFILE_LAYER: String = "profile-"
private const val PREFIX_SEPARATOR: String = "_"

internal class SectionLoader(
    private val store: ConfigStore,
    private val layout: Layout,
    private val profiles: List<String>,
    private val overrides: Overrides,
    private val origins: Origins,
    private val findings: Findings,
    private val fileSystem: FileSystem,
) {
    private val isProduction: Boolean get() = ProfileNames.PRODUCTION in profiles

    suspend fun <M, B> open(section: Section<M, B>): Opened<M, B>? {
        val id = section.id
        return when (val opening = store.open(section.definition) { declare(id) }) {
            is Opening.Opened -> opened(section, opening)
            is Opening.Invalid -> null.also { diagnosed(id, opening.diagnostics) }
            is Opening.Corrupt -> null.also { corrupt(opening) }
            is Opening.TooNew -> null.also { tooNew(id, opening) }
            is Opening.Unavailable -> null.also { unavailable(id, opening) }
        }
    }

    private fun <M, B> opened(section: Section<M, B>, opening: Opening.Opened<M>): Opened<M, B> {
        opening.warnings.forEach { warning -> found(section.id, warning, isError = isRefused(warning)) }
        val found = Opened(section = section, config = opening.config, warnings = opening.warnings)
        checkExposure(found)
        return found
    }

    private fun checkExposure(opened: Opened<*, *>) {
        val secrets = opened.secrets.keys
        val exposed = overrides.of(opened.id).keys.filter { pointer -> pointer in secrets }
        exposed.forEach { pointer ->
            val text = "--set -> /${opened.id}${pointer.text}: $EXPOSED"
            if (isProduction) findings.error(text)
            if (!isProduction) findings.warning(text)
        }
    }

    private fun diagnosed(id: String, diagnostics: List<ConfigDiagnostic>) {
        diagnostics.forEach { diagnostic -> found(id = id, diagnostic = diagnostic, isError = diagnostic.isError) }
    }

    private fun corrupt(opening: Opening.Corrupt) {
        val place = origins.syntaxPlaceOf(opening.resource)
        opening.diagnostics.forEach { diagnostic -> findings.diagnostic(place, diagnostic) }
    }

    private fun found(id: String, diagnostic: ConfigDiagnostic, isError: Boolean) {
        findings.diagnostic(place = origins.placeOf(id, diagnostic), diagnostic = diagnostic, isError = isError)
    }

    private fun tooNew(id: String, opening: Opening.TooNew) {
        val resource = SafeText.quoted(opening.resource)
        findings.error("/$id: $resource has version ${opening.stored}, newer than ${opening.supported}")
    }

    private suspend fun unavailable(id: String, opening: Opening.Unavailable) {
        val resource = opening.resource ?: Layout.FILE
        val problem = Path.parseOrNull(resource)?.let { path -> fileSystem.linkProblemOf(path) }
        val isDenied = opening.failure == StorageFailure.AccessDenied
        val denial = DENIED.takeIf { isDenied }
        val unread = "/$id: ${SafeText.quoted(resource)} cannot be read (${opening.failure})"
        findings.error(listOfNotNull(unread, problem, denial).joinToString(separator = ": it "))
    }

    private fun OpeningBuilder.declare(id: String) {
        layer(id = id, name = LAYER, file = Layout.FILE)
        profiles.forEachIndexed { index, profile ->
            layer(id = id, name = "$PROFILE_LAYER$index-", file = Layout.fileOf(profile))
        }
        environmentPrefix = environmentPrefixOf(id)
        overrides.of(id).forEach { (pointer, value) -> override(pointer, value) }
    }

    private fun OpeningBuilder.layer(id: String, name: String, file: String) {
        layout.configs.indices.forEach { index ->
            scope(ConfigScope("$name$index"), "${Layout.CONFIG}$index://$file") {
                at = JsonPointer.ROOT.child(id)
                isReadOnly = true
            }
        }
    }

    private fun isRefused(warning: ConfigDiagnostic): Boolean =
        isProduction && warning.code == ConfigurationViolationCodes.PLAINTEXT_SECRET

    companion object {
        private const val EXPOSED: String = "The secret stands on the command line, where other users and the shell " +
            "history may show it; store a reference such as \${env:NAME} in a file"

        private const val DENIED: String = "gives this process no permission to read it"

        fun environmentPrefixOf(id: String): String =
            LaunchParameters.PREFIX + PREFIX_SEPARATOR + id.uppercase().replace(oldChar = '-', newChar = '_')
    }
}
