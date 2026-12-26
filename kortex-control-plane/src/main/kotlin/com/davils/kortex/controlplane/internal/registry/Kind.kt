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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.serialization.KSerializer

internal class Kind<T>(
    val name: ControlPlaneKind,
    val serializer: KSerializer<T>,
    val nameOf: (T) -> String,
    val versionOf: (T) -> Long?,
    val versioned: (T, Long?) -> T,
    private val labelsOf: (T) -> Map<String, String>?,
    private val maxBytes: Int = RegistryLimits.MAX_VALUE_BYTES,
    private val ownerOf: (T) -> String? = { _ -> null },
) {
    val prefix: ByteString = (ROOT + name.value + "/").encodeToByteString()

    val pageSize: Int = minOf(a = RegistryLimits.PAGE_SIZE, b = RegistryLimits.MAX_PAGE_BYTES / maxBytes)

    fun isFitting(resource: T, encoded: ByteString): Boolean {
        val keys = labelsOf(resource)?.keys.orEmpty()
        return encoded.size <= maxBytes && keys.all { key -> key.length <= RegistryLimits.MAX_LABEL_KEY }
    }

    fun isWithin(resource: T, scope: String?): Boolean = scope == null || ownerOf(resource) == scope

    fun keyOf(resource: String): ByteString = (ROOT + name.value + "/" + resource).encodeToByteString()

    fun resourceOf(key: ByteString): String {
        val text = key.toByteArray().decodeToString()
        return text.substringAfterLast('/')
    }

    private companion object {
        private const val ROOT: String = "/kortex/registry/"
    }
}
