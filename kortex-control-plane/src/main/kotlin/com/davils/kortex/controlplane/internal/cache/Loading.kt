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
package com.davils.kortex.controlplane.internal.cache

import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.controlplane.internal.registry.decode
import com.davils.kvant.core.kv.KeyValue
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentHashMapOf

internal class Loading<T>(val head: Head, val historyFrom: Long) {
    val items: PersistentMap.Builder<String, T> = persistentHashMapOf<String, T>().builder()
    val leases: PersistentMap.Builder<String, Long> = persistentHashMapOf<String, Long>().builder()
    val unreadable: PersistentMap.Builder<String, Long> = persistentHashMapOf<String, Long>().builder()
    val sizes: MutableMap<String, Int> = mutableMapOf()
    val history: MutableList<Change<T>> = mutableListOf()

    fun load(found: KeyValue, kind: Kind<T>) {
        val resource = kind.decode(found)
        if (resource == null) unreadable[kind.resourceOf(found.key)] = found.modRevision
        resource?.let { read -> loaded(found, read, kind) }
    }

    private fun loaded(found: KeyValue, resource: T, kind: Kind<T>) {
        val name = kind.nameOf(resource)
        items[name] = resource
        sizes[name] = found.value.size
        if (found.lease != NO_LEASE) leases[name] = found.lease
    }

    fun changesFrom(before: Map<String, T>, revision: Long): List<Change<T>> {
        val after = items.build()
        val removed = before.keys.filter { name -> name !in after }.map { name -> Change.Deleted(revision, name) }
        val changed = after.filter { (name, resource) -> before[name] != resource }
        val put = changed.map { (name, resource) ->
            Change.Put(revision = revision, resource = resource, bytes = sizes[name] ?: 0)
        }
        return removed + put
    }

    private companion object {
        private const val NO_LEASE: Long = 0L
    }
}
