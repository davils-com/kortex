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
import com.davils.kortex.addon.config.ReloadEvent
import com.davils.kortex.core.launch.ReloadableSection
import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class SectionFiles(sections: List<ReloadableSection>) : TuningSource {
    private val watched: Map<String, WatchedSection> = sections.map(::WatchedSection).associateBy(WatchedSection::id)
    private val reading: Mutex = Mutex()
    private val held: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())
    private val broken: MutableStateFlow<Set<String>> = MutableStateFlow(emptySet())

    val waiting: StateFlow<Set<String>> = held.asStateFlow()

    val refused: StateFlow<Set<String>> = broken.asStateFlow()

    override fun patchesOf(section: String): Flow<RemotePatch?> {
        val found = watched[section] ?: return flowOf(null)
        return found.patches
    }

    override fun acknowledge(section: String, patch: RemotePatch, isApplied: Boolean) {
        watched[section]?.answered(patch = patch, isApplied = isApplied)
    }

    suspend fun check(): List<ReloadEvent> = reading.withLock {
        val sections = watched.values
        val events = sections.flatMap { section -> section.check() }
        held.value = idsOf(sections.filter(WatchedSection::isWaiting))
        broken.value = idsOf(sections.filter(WatchedSection::isRefused))
        events
    }

    private fun idsOf(found: List<WatchedSection>): Set<String> = found.map(WatchedSection::id).toSet()
}
