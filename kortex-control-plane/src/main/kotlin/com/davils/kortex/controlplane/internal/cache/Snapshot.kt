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

import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentHashMapOf

internal class Snapshot<T>(
    val revision: Long,
    val items: PersistentMap<String, T>,
    val history: History<T>,
    val isLoaded: Boolean,
    val isOutdated: Boolean = false,
    val leases: PersistentMap<String, Long> = persistentHashMapOf(),
    val unreadable: PersistentMap<String, Long> = persistentHashMapOf(),
    val cluster: Long = NO_CLUSTER,
) {
    val isSynced: Boolean get() = isLoaded && !isOutdated

    fun changed(
        revision: Long = this.revision,
        items: PersistentMap<String, T> = this.items,
        history: History<T> = this.history,
        isLoaded: Boolean = this.isLoaded,
        isOutdated: Boolean = this.isOutdated,
        leases: PersistentMap<String, Long> = this.leases,
        unreadable: PersistentMap<String, Long> = this.unreadable,
    ): Snapshot<T> = Snapshot(
        revision = revision,
        items = items,
        history = history,
        isLoaded = isLoaded,
        isOutdated = isOutdated,
        leases = leases,
        unreadable = unreadable,
        cluster = cluster,
    )

    companion object {
        const val NO_CLUSTER: Long = 0L

        fun <T> empty(cluster: Long = NO_CLUSTER): Snapshot<T> = Snapshot(
            revision = 0L,
            items = persistentHashMapOf(),
            history = History(),
            isLoaded = false,
            cluster = cluster,
        )
    }
}
