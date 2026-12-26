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

package com.davils.kortex.addon.config.internal

import kotlinx.serialization.json.JsonObject

internal class SectionReading(
    val change: SectionChange,
    val isWaiting: Boolean = false,
    val problems: List<String> = emptyList(),
) {
    fun refused(problems: List<String>): SectionReading =
        SectionReading(change = change, isWaiting = isWaiting, problems = problems)

    companion object {
        val Started: SectionReading = SectionReading(SectionChange(patch = JsonObject(emptyMap()), isWhole = true))
    }
}
