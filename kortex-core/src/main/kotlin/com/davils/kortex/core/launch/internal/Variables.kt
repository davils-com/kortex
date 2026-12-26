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
import com.davils.knot.environment.Environment
import com.davils.konfig.core.layer.ConfigLayer
import com.davils.konfig.core.layer.ConfigLayers
import com.davils.konfig.core.origin.ConfigOrigin
import com.davils.kore.core.text.closestMatch
import com.davils.kortex.core.configuration.Section
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind

private const val MOST_VARIABLES: Int = 64

internal class Variables(private val sections: List<Section<*, *>>, private val environment: Environment) {
    private val used: Map<String, List<String>> = sections.associate { section -> section.id to usedBy(section) }

    fun of(section: String): List<String> = used.getValue(section)

    fun sourceOf(section: String, pointer: JsonPointer): String? {
        val variable = ConfigLayers.variableOf(SectionLoader.environmentPrefixOf(section), pointer)
        return variable.takeIf { name -> name in of(section) }
    }

    fun isServiceLink(variable: String): Boolean {
        val value = listOfNotNull(environment.variable(variable))
        return LINK_NAME.matches(variable) || value.any(LINK_VALUE::containsMatchIn)
    }

    fun warnOfUnused(findings: Findings) {
        val known = used.values.flatten().toSet() + OPTIONS
        val prefixes = sections.map { section -> SectionLoader.environmentPrefixOf(section.id) + SEPARATOR }
        val named = environment.names.filter { name -> prefixes.any { prefix -> name.startsWith(prefix) } }
        val unused = named.filter { name -> name !in known && !isServiceLink(name) }
        val candidates = sections.flatMap { section -> namesOf(section) }
        val shown = unused.sorted().take(MOST_VARIABLES)
        shown.forEach { name ->
            val meant = closestMatch(token = name, candidates = candidates)
            val hint = meant?.let { found -> "; did you mean $found?" }.orEmpty()
            findings.warning("the environment variable $name sets no value of a section$hint")
        }
    }

    private fun usedBy(section: Section<*, *>): List<String> {
        val prefix = SectionLoader.environmentPrefixOf(section.id)
        val reading = ConfigLayers.environment(section.definition, prefix, environment)
        val origins = reading.layers.map(ConfigLayer::origin)
        return origins.filterIsInstance<ConfigOrigin.Environment>().map(ConfigOrigin.Environment::variable)
    }

    private fun namesOf(section: Section<*, *>): List<String> {
        val prefix = SectionLoader.environmentPrefixOf(section.id)
        val root = section.definition.serializer.descriptor
        val places = placesIn(descriptor = root, tokens = emptyList(), visited = emptySet())
        return places.map { tokens -> ConfigLayers.variableOf(prefix, JsonPointer.of(tokens)) }
    }

    private fun placesIn(
        descriptor: SerialDescriptor,
        tokens: List<String>,
        visited: Set<String>,
    ): List<List<String>> {
        val isRecord = descriptor.kind == StructureKind.CLASS && descriptor.serialName !in visited
        if (!isRecord) return listOf(tokens)
        return (0 until descriptor.elementsCount).flatMap { index ->
            placesIn(
                descriptor = descriptor.getElementDescriptor(index),
                tokens = tokens + descriptor.getElementName(index),
                visited = visited + descriptor.serialName,
            )
        }
    }

    private companion object {
        const val SEPARATOR: String = "_"
        val OPTIONS: Set<String> = setOf("KORTEX_CONFIG", "KORTEX_PROFILE", "KORTEX_SECRETS")
        val LINK_NAME: Regex = Regex(".*_(SERVICE_HOST|SERVICE_PORT(_[A-Z0-9_]+)?|PORT_[0-9]+_[A-Z]+(_[A-Z]+)?)")
        val LINK_VALUE: Regex = Regex("^(tcp|udp|sctp)://")
    }
}
