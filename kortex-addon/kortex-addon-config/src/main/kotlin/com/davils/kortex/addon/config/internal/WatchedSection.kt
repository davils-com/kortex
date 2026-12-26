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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.config.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.config.ReloadEvent
import com.davils.kortex.core.launch.ReloadableSection
import com.davils.kortex.core.launch.SectionReload
import com.davils.kortex.core.tuning.RemotePatch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart

internal class WatchedSection(private val section: ReloadableSection) {
    private val reading: MutableStateFlow<SectionReading> = MutableStateFlow(SectionReading.Started)
    private val latest: MutableStateFlow<RemotePatch?> = MutableStateFlow(null)
    private val declined: MutableStateFlow<RemotePatch?> = MutableStateFlow(null)
    private val heard: MutableStateFlow<Boolean> = MutableStateFlow(false)
    private var revision: Long = 0

    val id: String get() = section.id

    val isWaiting: Boolean get() = reading.value.isWaiting

    val isRefused: Boolean get() = reading.value.problems.isNotEmpty()

    val patches: Flow<RemotePatch?> = latest.onStart { heard.value = true }

    fun answered(patch: RemotePatch, isApplied: Boolean) {
        declined.value = patch.takeUnless { isApplied }
    }

    suspend fun check(): List<ReloadEvent> {
        val read = attempted { section.reload() }
        return when (val found = read.getOrDefault(unreadable)) {
            is SectionReload.Refused -> refused(found.problems)
            is SectionReload.Current -> changed(found)
        }
    }

    private fun refused(problems: List<String>): List<ReloadEvent> {
        val before = reading.value
        reading.value = before.refused(problems)
        return listOf(ReloadEvent.Refused(section = id, problems = problems)).filter { before.problems != problems }
    }

    private fun changed(current: SectionReload.Current): List<ReloadEvent> {
        val before = reading.value
        val change = SectionChange.between(started = section.initial, current = current.values)
        val isChanged = change != before.change
        val isTaken = change.isWhole && heard.value
        val isNew = latest.value?.patch.orEmpty() != change.patch
        if (isTaken && isNew) latest.value = patchOf(change)
        val isHeld = !isTaken && !change.isEmpty
        val isWaiting = current.isRestartNeeded || isHeld || isDeclined()
        val next = SectionReading(change = change, isWaiting = isWaiting)
        reading.value = next
        val told = ReloadEvent.Changed(section = id, keys = change.keys).takeIf { isChanged && !change.isEmpty }
        val waits = ReloadEvent.RestartRequired(id).takeIf { next.isWaiting && !before.isWaiting }
        return listOfNotNull(told, waits)
    }

    private fun isDeclined(): Boolean = listOfNotNull(declined.value).any { patch -> patch === latest.value }

    private fun patchOf(change: SectionChange): RemotePatch? {
        if (change.isEmpty) return null
        revision += 1
        return RemotePatch(patch = change.patch, source = SOURCE, revision = revision)
    }

    private companion object {
        const val SOURCE: String = "files"
        val unreadable: SectionReload = SectionReload.Refused(listOf("cannot be read"))
    }
}
