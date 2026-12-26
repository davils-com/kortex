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

package com.davils.kortex.addon.job.internal

import com.davils.katalog.core.file.FileLock
import com.davils.katalog.core.path.Path
import com.davils.kortex.core.coordination.Fence
import kotlin.time.Instant

internal class FileTerm(val lock: FileLock, val fence: Fence, claims: List<Pair<Path, Instant>>) {
    private val kept: MutableMap<Path, Instant> = claims.sortedBy { (_, at) -> at }.toMap(linkedMapOf())

    val size: Int get() = kept.size

    fun isLed(asked: Fence): Boolean = lock.isHeld && asked == fence

    fun keep(path: Path, at: Instant) {
        kept[path] = at
    }

    fun expired(before: Instant): List<Path> {
        val found = kept.entries.takeWhile { (_, at) -> at < before }.map { (path, _) -> path }
        kept -= found.toSet()
        return found
    }
}
