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
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList

internal class History<T>(
    val changes: PersistentList<Change<T>> = persistentListOf(),
    val oldest: Long = 0L,
    val bytes: Long = 0L,
) {
    fun adding(added: List<Change<T>>, limits: CacheLimits): History<T> {
        val all = changes.addingAll(added)
        var size = bytes + added.sumOf { change -> change.bytes.toLong() }
        var excess = 0
        while (all.size - excess > limits.maxHistory || size > limits.maxHistoryBytes) {
            size -= all[excess].bytes
            excess += 1
        }
        if (excess == 0) return History(changes = all, oldest = oldest, bytes = size)
        val kept = all.subList(fromIndex = excess, toIndex = all.size).toPersistentList()
        return History(changes = kept, oldest = all[excess - 1].revision, bytes = size)
    }
}
