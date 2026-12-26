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

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.getOrNull
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.readBytes
import com.davils.konfig.core.ConfigurationLimits
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText
import com.davils.kore.core.text.closestMatch
import kotlinx.io.bytestring.decodeToString

private const val MOST_KEYS: Int = 64

internal class ConfigFiles(private val files: Map<String, ConfigFile>) {
    fun of(resource: String): ConfigFile = files.getOrElse(resource) { ConfigFile(name = resource, text = "") }

    fun warnOfUnknown(sections: List<String>, findings: Findings) {
        files.values.forEach { file ->
            val unknown = file.keys.filterKeys { key -> key !in sections && !isReserved(key) }
            unknown.entries.take(MOST_KEYS).forEach { (key, place) ->
                val meant = closestMatch(token = key, candidates = sections)
                val hint = meant?.let { found -> "; did you mean $found?" }.orEmpty()
                findings.warning("config:$place: ${SafeText.quoted(key)} is no section of the application$hint")
            }
        }
    }

    private fun isReserved(key: String): Boolean = key.startsWith("$") || key.startsWith("x-")

    companion object {
        suspend fun read(fileSystem: FileSystem, layout: Layout, profiles: List<String>): ConfigFiles {
            val names = listOf(Layout.FILE) + profiles.map(Layout::fileOf)
            val resources = layout.configs.indices.flatMap { index ->
                names.map { name -> "${Layout.CONFIG}$index://$name" }
            }
            val files = resources.mapNotNull { resource -> fileOf(fileSystem, resource) }
            return ConfigFiles(files.associateBy(ConfigFile::name))
        }

        private suspend fun fileOf(fileSystem: FileSystem, resource: String): ConfigFile? {
            val limit = ConfigurationLimits.MAX_TEXT_LENGTH
            val read = fileSystem.readBytes(path = Path.parse(resource), length = limit + 1L)
            val bytes = read.getOrNull() ?: return null
            return ConfigFile(name = resource, text = bytes.decodeToString()).takeIf { bytes.size <= limit }
        }
    }
}
