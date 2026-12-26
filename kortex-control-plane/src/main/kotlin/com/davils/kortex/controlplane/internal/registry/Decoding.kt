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

import com.davils.kore.core.failure.isolated
import com.davils.kvant.core.kv.KeyValue
import com.davils.kvant.core.watch.WatchEvent
import com.davils.kvant.core.watch.WatchEventType
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlinx.serialization.json.Json

internal val registryJson: Json = Json { ignoreUnknownKeys = true }

internal fun <T> Kind<T>.decode(found: KeyValue): T? {
    val decoded = isolated { registryJson.decodeFromString(serializer, found.value.toByteArray().decodeToString()) }
    return decoded.getOrNull()?.let { resource -> versioned(resource, found.modRevision) }
}

internal fun <T> Kind<T>.changeOf(event: WatchEvent): Change.Mutation<T> = when (event.type) {
    WatchEventType.PUT -> {
        decode(event.kv)?.let { resource ->
            Change.Put(revision = event.kv.modRevision, resource = resource, bytes = event.kv.value.size)
        } ?: Change.Deleted(revision = event.kv.modRevision, name = resourceOf(event.kv.key))
    }

    WatchEventType.DELETE -> {
        Change.Deleted(revision = event.kv.modRevision, name = resourceOf(event.kv.key))
    }
}

internal fun isUnreadable(event: WatchEvent, change: Change.Mutation<*>): Boolean =
    event.type == WatchEventType.PUT && change is Change.Deleted

internal fun <T> Kind<T>.encoded(resource: T): ByteString =
    registryJson.encodeToString(serializer, versioned(resource, null)).encodeToByteString()
