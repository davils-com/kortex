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

import com.davils.konfig.core.ConfigurationViolationCodes
import com.davils.konfig.core.diagnostic.ConfigDiagnostic
import com.davils.konfig.store.ConfigResult
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kortex.core.launch.ReloadableSection
import com.davils.kortex.core.launch.SectionReload
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

private const val MAX_PROBLEMS: Int = 16
private const val UNREADABLE: String = "cannot be read"
private const val PLAINTEXT: String = "turns TLS off"

private val JSON: Json = Json { encodeDefaults = true }

internal class Reloading<M>(private val opened: Opened<M, *>, private val isProduction: Boolean) {
    private val started = opened.secrets

    fun section(): ReloadableSection = ReloadableSection(id = opened.id, initial = values(), reading = ::reload)

    private suspend fun reload(): SectionReload {
        val result = opened.config.reload()
        val problems = problemsOf(result) + exposed()
        if (problems.isNotEmpty()) return SectionReload.Refused(problems.take(MAX_PROBLEMS))
        val pending = opened.config.pendingRestart.value
        val isRestartNeeded = opened.secrets != started || pending.isNotEmpty()
        return SectionReload.Current(values = values(), isRestartNeeded = isRestartNeeded)
    }

    private fun problemsOf(result: ConfigResult): List<String> {
        val isValid = result == ConfigResult.Unchanged || result is ConfigResult.Applied
        if (isValid) return emptyList()
        val diagnostics = (result as? ConfigResult.Rejected)?.diagnostics.orEmpty()
        val errors = diagnostics.filter { diagnostic -> diagnostic.isError }
        return errors.map(::shown).ifEmpty { listOf(UNREADABLE) }
    }

    private fun exposed(): List<String> {
        if (!isProduction) return emptyList()
        val warnings = opened.config.warnings.value
        val plain = warnings.filter { warning -> warning.code == ConfigurationViolationCodes.PLAINTEXT_SECRET }
        return plain.map(::shown) + listOf(PLAINTEXT).filter { opened.isPlaintext }
    }

    private fun shown(diagnostic: ConfigDiagnostic): String =
        SafeText.quoted(diagnostic.pointer.toString()) + " [${diagnostic.code.value}]"

    private fun values(): JsonObject {
        val encoded = JSON.encodeToJsonElement(opened.section.definition.serializer, opened.config.value.value)
        return encoded.jsonObject
    }
}
