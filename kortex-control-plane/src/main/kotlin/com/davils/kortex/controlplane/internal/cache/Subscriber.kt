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
import kotlinx.coroutines.channels.Channel

internal class Subscriber<T>(capacity: Int, private val start: Long) {
    @Volatile
    var isEnded: Boolean = false
        private set

    val changes: Channel<Change<T>> = Channel(capacity)

    fun isBehind(revision: Long): Boolean = revision < start

    fun offer(change: Change<T>): Boolean = change.revision <= start || changes.trySend(change).isSuccess

    fun evict() {
        changes.close()
    }

    fun end() {
        isEnded = true
        changes.close()
    }
}
