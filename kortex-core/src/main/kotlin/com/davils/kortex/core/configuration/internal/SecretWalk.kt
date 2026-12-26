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

@file:OptIn(ExperimentalSerializationApi::class)

package com.davils.kortex.core.configuration.internal

import com.davils.kaml.document.pointer.JsonPointer
import com.davils.konfig.core.secret.Secret
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.encoding.AbstractEncoder
import kotlinx.serialization.modules.EmptySerializersModule
import kotlinx.serialization.modules.SerializersModule

internal class SecretWalk : AbstractEncoder() {
    private val found: MutableMap<JsonPointer, Secret> = linkedMapOf()
    private val places: ArrayDeque<String?> = ArrayDeque()
    private var isKey: Boolean = false
    private var key: String = ""

    override val serializersModule: SerializersModule = EmptySerializersModule()

    override fun beginStructure(descriptor: SerialDescriptor): AbstractEncoder {
        places.addLast(null)
        return this
    }

    override fun endStructure(descriptor: SerialDescriptor) {
        val _ = places.removeLast()
    }

    override fun encodeElement(descriptor: SerialDescriptor, index: Int): Boolean {
        isKey = descriptor.kind == StructureKind.MAP && index % 2 == 0
        val _ = places.removeLast()
        places.addLast(placeOf(descriptor, index))
        return true
    }

    override fun encodeValue(value: Any) {
        if (isKey) key = value.toString()
    }

    override fun encodeEnum(enumDescriptor: SerialDescriptor, index: Int) {
        encodeValue(enumDescriptor.getElementName(index))
    }

    override fun encodeNull(): Unit = Unit

    override fun <T> encodeSerializableValue(serializer: SerializationStrategy<T>, value: T) {
        if (value !is Secret) return super.encodeSerializableValue(serializer, value)
        found[JsonPointer.of(places.filterNotNull())] = value
    }

    private fun placeOf(descriptor: SerialDescriptor, index: Int): String? {
        val isMap = descriptor.kind == StructureKind.MAP
        val isMapKey = isMap && isKey
        val name = key.takeIf { isMap } ?: descriptor.getElementName(index)
        return name.takeUnless { isMapKey || descriptor.kind is PolymorphicKind }
    }

    companion object {
        fun <M> secretsOf(serializer: SerializationStrategy<M>, model: M): Map<JsonPointer, Secret> {
            val walk = SecretWalk()
            walk.encodeSerializableValue(serializer, model)
            return walk.found
        }
    }
}
