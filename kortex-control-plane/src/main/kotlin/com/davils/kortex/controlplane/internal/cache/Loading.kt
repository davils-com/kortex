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
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentHashMapOf

internal data class Loading<T>(val revision: Long, val historyFrom: Long) {
    val items: PersistentMap.Builder<String, T> = persistentHashMapOf<String, T>().builder()
    val leases: PersistentMap.Builder<String, Long> = persistentHashMapOf<String, Long>().builder()
    val unreadable: PersistentMap.Builder<String, Long> = persistentHashMapOf<String, Long>().builder()
    val history: MutableList<Change<T>> = mutableListOf()
}
