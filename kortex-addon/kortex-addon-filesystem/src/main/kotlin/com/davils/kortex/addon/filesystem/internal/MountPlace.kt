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

package com.davils.kortex.addon.filesystem.internal

import com.davils.katalog.files.FilePath
import com.davils.kortex.addon.filesystem.MountEvent
import com.davils.kortex.addon.filesystem.MountWriters

internal class MountPlace(
    val name: String,
    real: FilePath?,
    private val mode: Int?,
    private val isReachable: Boolean,
    private val isAlterable: Boolean,
    private val isWritable: Boolean,
    private val isLeaving: Boolean,
) {
    private val roots: List<FilePath> = listOfNotNull(real)

    val event: MountEvent? get() = MountEvent.WritersUnknown(name).takeIf { mode == null }

    fun problemOf(writers: MountWriters, guarded: List<FilePath>, others: List<MountPlace>): String? {
        val outer = others.firstOrNull(::isExposedBy)
        val isSecret = guarded.any { secret -> isInside(secret) || holds(secret) }
        val found = "is missing".takeIf { roots.isEmpty() }
            ?: "is mounted with links that may leave it".takeIf { isLeaving }
            ?: "reaches the key material of the service".takeIf { isSecret }
            ?: writersProblemOf(writers)
            ?: "cannot be read by the service".takeUnless { isReachable }
            ?: "cannot be written by the service".takeIf { isWritable && !isAlterable }
            ?: outer?.let { mount -> "lies in the one of ${mount.name}, and one of them may be written" }
        return found?.let { problem -> "The directory of the mount $name $problem" }
    }

    private fun writersProblemOf(writers: MountWriters): String? {
        val found = mode ?: 0
        val isGroupWriting = found and GROUP != 0 && writers == MountWriters.Owner
        val isEveryoneWriting = found and OTHERS != 0 && writers != MountWriters.Everyone
        return "may be written by everyone".takeIf { isEveryoneWriting }
            ?: "may be written by its group".takeIf { isGroupWriting }
    }

    private fun isExposedBy(outer: MountPlace): Boolean {
        val isWritten = isWritable || outer.isWritable
        return this !== outer && isWritten && outer.roots.any(::isInside)
    }

    private fun isInside(directory: FilePath): Boolean = roots.any { root -> root.startsWith(directory) }

    private fun holds(directory: FilePath): Boolean = roots.any(directory::startsWith)

    private companion object {
        const val GROUP: Int = 0x10
        const val OTHERS: Int = 0x02
    }
}
