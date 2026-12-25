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

import com.davils.kaml.core.YamlParseResult
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.yaml
import com.davils.kaml.document.pointer.at
import com.davils.konfig.store.InspectedResource
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kortex.core.launch.LaunchConfiguration

private const val INDENT: String = "  "
private const val UNSET: String = "(not set)"

internal class Reports(
    private val configuration: LaunchConfiguration,
    private val layout: Layout,
    private val profiles: List<String>,
) {
    fun effective(opened: List<Opened<*, *>>, fingerprint: String): String = buildString {
        header(fingerprint)
        opened.forEach { section ->
            appendLine("${section.id}:")
            val lines = section.text.lineSequence()
            lines.filter(String::isNotBlank).forEach { line -> appendLine(INDENT + line) }
        }
    }

    fun explained(pointer: Pointer, opened: Opened<*, *>): String = buildString {
        val config = opened.config
        val pending = config.pendingRestart.value
        appendLine(SafeText.quoted(pointer.text))
        appendLine("${INDENT}value: ${valueAt(opened.text, pointer)}")
        appendLine("${INDENT}origin: ${config.originOf(pointer.inner)}")
        appendLine("${INDENT}pending restart: ${pointer.inner in pending}")
    }

    fun checked(opened: List<Opened<*, *>>, fingerprint: String, findings: Findings, origins: Origins): String =
        buildString {
            header(fingerprint)
            sources(opened, origins)
            findings.warnings.forEach { warning -> appendLine("# warning $warning") }
            val verdict = "ready".takeIf { findings.isClean } ?: "refused"
            appendLine("# $verdict")
        }

    private fun StringBuilder.sources(opened: List<Opened<*, *>>, origins: Origins) {
        opened.forEach { section ->
            val inspection = section.config.inspect()
            val present = inspection.resources.filter(InspectedResource::isPresent)
            val resources = present.map { resource -> "${resource.name} (${resource.role})" }
            val sources = (resources + origins.sourcesOf(section.id)).joinToString()
            appendLine("# section ${section.id}: ${sources.ifEmpty { "defaults" }}")
        }
    }

    fun problems(findings: Findings): String = buildString {
        findings.errors.forEach { error -> appendLine(error) }
        findings.warnings.forEach { warning -> appendLine("warning: $warning") }
    }

    private fun StringBuilder.header(fingerprint: String) {
        appendLine("# ${configuration.name} ${configuration.version}")
        val shownProfiles = profiles.joinToString().ifEmpty { "none" }
        appendLine("# profiles: $shownProfiles")
        layout.configs.forEachIndexed { index, directory ->
            appendLine("# ${Layout.CONFIG}$index: ${SafeText.quoted(directory)}")
        }
        appendLine("# fingerprint: $fingerprint")
    }

    private fun valueAt(text: String, pointer: Pointer): String {
        val format = yaml {}
        val parsed = format.parse(text) as YamlParseResult.Parsed
        val document = parsed.stream.documents.first()
        val node: YamlNode? = document.root.at(pointer.inner)
        return node?.let { found -> SafeText.text(format.emit(found).trim()) } ?: UNSET
    }
}
