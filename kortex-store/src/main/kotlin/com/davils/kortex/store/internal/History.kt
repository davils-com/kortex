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

package com.davils.kortex.store.internal

import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.Revision

internal class History {
    private val revisions: ArrayList<Revision> = ArrayList()
    private val values: ArrayList<KeyValue?> = ArrayList()

    val current: KeyValue? get() = values.lastOrNull()

    val isEmpty: Boolean get() = revisions.isEmpty()

    val versions: List<Pair<Revision, KeyValue?>> get() = revisions.zip(values)

    fun add(revision: Revision, value: KeyValue?) {
        revisions += revision
        values += value
    }

    fun changeAt(revision: Revision): Pair<KeyValue?, KeyValue?> {
        val index = revisions.indexOf(revision)
        return values[index] to values.getOrNull(index - 1)
    }

    fun at(revision: Revision): KeyValue? {
        val index = revisions.indexOfLast { written -> written <= revision }
        return values.getOrNull(index)
    }

    fun compact(revision: Revision, sizeOf: (KeyValue?) -> Long): Long {
        val newest = revisions.indexOfLast { written -> written <= revision }
        val kept = newest.coerceAtLeast(0)
        val isTombstoneDropped = newest >= 0 && values[newest] == null
        val dropped = (kept + 1).takeIf { isTombstoneDropped } ?: kept
        val freed = values.take(dropped).sumOf(sizeOf)
        revisions.subList(0, dropped).clear()
        values.subList(0, dropped).clear()
        return freed
    }
}
