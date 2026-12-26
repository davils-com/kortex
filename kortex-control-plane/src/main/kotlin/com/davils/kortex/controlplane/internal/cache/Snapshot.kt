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
import kotlinx.collections.immutable.PersistentList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentHashMapOf
import kotlinx.collections.immutable.persistentListOf

internal class Snapshot<T>(
    val revision: Long,
    val items: PersistentMap<String, T>,
    val history: PersistentList<Change<T>>,
    val oldest: Long,
    val isSynced: Boolean,
    val leases: PersistentMap<String, Long> = persistentHashMapOf(),
    val unreadable: PersistentMap<String, Long> = persistentHashMapOf(),
) {
    fun changed(
        revision: Long = this.revision,
        items: PersistentMap<String, T> = this.items,
        history: PersistentList<Change<T>> = this.history,
        oldest: Long = this.oldest,
        isSynced: Boolean = this.isSynced,
        leases: PersistentMap<String, Long> = this.leases,
        unreadable: PersistentMap<String, Long> = this.unreadable,
    ): Snapshot<T> = Snapshot(
        revision = revision,
        items = items,
        history = history,
        oldest = oldest,
        isSynced = isSynced,
        leases = leases,
        unreadable = unreadable,
    )

    companion object {
        fun <T> empty(): Snapshot<T> = Snapshot(
            revision = 0L,
            items = persistentHashMapOf(),
            history = persistentListOf(),
            oldest = 0L,
            isSynced = false,
        )
    }
}
