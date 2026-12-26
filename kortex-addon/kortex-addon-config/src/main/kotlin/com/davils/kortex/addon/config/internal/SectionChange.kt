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

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject

internal data class SectionChange(val patch: JsonObject, val isWhole: Boolean) {
    val isEmpty: Boolean get() = patch.isEmpty() && isWhole

    val keys: List<String> get() = patch.keys.sorted()

    companion object {
        fun between(started: JsonObject, current: JsonObject): SectionChange {
            val before = started.filterValues { value -> value != JsonNull }
            val after = current.filterValues { value -> value != JsonNull }
            val changed = after.filter { (key, value) -> value != before[key] }
            val nested = changed.keys.mapNotNull { key ->
                nestedOf(before = before[key], after = after[key])?.let { change -> key to change }
            }
            val patch = changed + nested.associate { (key, change) -> key to change.patch }
            val isWhole = after.keys.containsAll(before.keys) && nested.all { (_, change) -> change.isWhole }
            return SectionChange(patch = JsonObject(patch), isWhole = isWhole)
        }

        private fun nestedOf(before: JsonElement?, after: JsonElement?): SectionChange? {
            val isNested = before is JsonObject && after is JsonObject
            if (!isNested) return null
            return between(started = before, current = after)
        }
    }
}
