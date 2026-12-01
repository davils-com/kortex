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
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.text.SafeText

private const val ASSIGNMENT: Char = '='

internal class Overrides(texts: List<String>, private val sections: Set<String>, findings: Findings) {
    private val values: MutableMap<String, MutableMap<JsonPointer, String>> = mutableMapOf()

    init {
        texts.forEachIndexed { index, text ->
            val name = text.substringBefore(ASSIGNMENT)
            val assignment = assignmentOf(name).takeIf { ASSIGNMENT in text }
            if (assignment == null) {
                findings.error("--set #${index + 1} ${SafeText.quoted(name)} assigns no value of a section")
            }
            assignment?.let { found -> valuesOf(found.section)[found.inner] = text.substringAfter(ASSIGNMENT) }
        }
    }

    fun of(section: String): Map<JsonPointer, String> = values[section].orEmpty()

    private fun assignmentOf(name: String): Pointer? {
        val pointer = Pointer.parseOrNull(name) ?: return null
        val isValue = pointer.section in sections && !pointer.inner.isRoot
        return pointer.takeIf { isValue }
    }

    private fun valuesOf(section: String): MutableMap<JsonPointer, String> = values.getOrPut(section) { linkedMapOf() }
}
