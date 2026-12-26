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

package com.davils.kortex.addon.authguard.internal.change

import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

internal class Freshness {
    private val sequence: AtomicLong = AtomicLong()
    private val changed: ConcurrentHashMap<String, Long> = ConcurrentHashMap()

    @Volatile
    private var begin: Long = 0

    fun now(): Long = sequence.get()

    fun change(keys: Collection<String>) {
        val at = sequence.incrementAndGet()
        if (changed.size + keys.size > MOST) forget()
        keys.forEach { key -> changed[key] = at }
    }

    fun forget() {
        begin = sequence.incrementAndGet()
        changed.clear()
    }

    fun isFresh(since: Long, keys: Collection<String>): Boolean =
        since >= begin && keys.none { key -> changed.getOrDefault(key, 0) > since }

    private companion object {
        private const val MOST: Int = 100_000
    }
}
