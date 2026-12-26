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

import com.davils.kaml.core.YamlParseResult
import com.davils.kaml.core.node.YamlNode
import com.davils.kaml.core.yaml
import com.davils.kaml.document.pointer.JsonPointer
import com.davils.kaml.document.pointer.at
import com.davils.kore.core.text.TextRange

private const val LINE_FEED: Char = '\n'

internal class ConfigFile(val name: String, private val text: String) {
    private val parsed: YamlParseResult = yaml {}.parse(text)

    private val root: YamlNode? = rootOf(parsed)

    val keys: Map<String, String> get() {
        val entries = (root as? YamlNode.Mapping)?.entries.orEmpty()
        val names = entries.mapNotNull { entry -> entry.key as? YamlNode.Scalar }
        return names.associate { key -> key.value to placeOf(key.range) }
    }

    val syntaxPlace: String get() {
        val problem = parsed.diagnostics.firstOrNull().takeIf { parsed is YamlParseResult.Failed }
        return placeOf(problem?.range)
    }

    fun placeOf(tokens: List<String>): String {
        val outwards = generateSequence(tokens) { found -> found.dropLast(1).takeIf { found.isNotEmpty() } }
        val node = outwards.firstNotNullOfOrNull { found -> root?.at(JsonPointer.of(found)) }
        return placeOf(node?.range)
    }

    private fun rootOf(result: YamlParseResult): YamlNode? {
        val parsedResult = result as? YamlParseResult.Parsed ?: return null
        val document = parsedResult.stream.documents.firstOrNull()
        return document?.root
    }

    private fun placeOf(range: TextRange?): String {
        val offset = range?.start ?: return name
        val before = text.take(offset)
        val line = before.count { char -> char == LINE_FEED } + 1
        val column = offset - before.lastIndexOf(LINE_FEED)
        return "$name:$line:$column"
    }
}
