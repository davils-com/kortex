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

package com.davils.kortex.core.launch.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.exists
import com.davils.katalog.core.file.getOrNull
import com.davils.katalog.core.path.Path
import com.davils.kore.core.text.closestMatch
import com.davils.kortex.core.launch.ProfileNames

private val WITHOUT_FILE: Set<String> = setOf(ProfileNames.PRODUCTION, ProfileNames.MOCK)

internal suspend fun warnOfProfiles(
    fileSystem: FileSystem,
    layout: Layout,
    profiles: List<String>,
    findings: Findings,
) {
    profiles.filter { profile -> profile !in WITHOUT_FILE }.forEach { profile ->
        val file = Layout.fileOf(profile)
        val paths = layout.configs.indices.map { index -> Path.parse("${Layout.CONFIG}$index://$file") }
        val isPresent = paths.any { path -> fileSystem.exists(path).getOrNull() != false }
        val meant = closestMatch(token = profile, candidates = WITHOUT_FILE)
        val hint = meant?.let { found -> "; did you mean $found?" }.orEmpty()
        if (!isPresent) findings.warning("--profile: no directory holds $file, so $profile changes nothing$hint")
    }
}

internal fun guard(profiles: List<String>, opened: List<Opened<*, *>>, findings: Findings) {
    if (ProfileNames.PRODUCTION !in profiles) return
    if (ProfileNames.MOCK in profiles) findings.error("the profile production refuses the profile mock")
    opened.filter(Opened<*, *>::isPlaintext).forEach { section ->
        findings.error("/${section.id}: turns TLS off, which the profile production refuses")
    }
}
