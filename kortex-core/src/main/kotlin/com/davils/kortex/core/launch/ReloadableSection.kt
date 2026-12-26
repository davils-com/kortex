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

package com.davils.kortex.core.launch

import com.davils.kore.core.annotation.DavilsInternal
import kotlinx.serialization.json.JsonObject

/**
 * A section of the configuration that can be read again while the service runs, for the addon `Config` of Kortex: from
 * the same files, profiles, variables and overrides, in the same order and with the same checks as at the start.
 *
 * Thread-safe.
 *
 * @property id the id of the section.
 * @property initial the effective values the service started with, with every secret masked.
 * @param reading reads the files again.
 * @since 1.0.0
 */
@DavilsInternal
public class ReloadableSection(
    public val id: String,
    public val initial: JsonObject,
    private val reading: suspend () -> SectionReload,
) {
    /**
     * Reads the files of the section again; the service itself keeps its values.
     *
     * @return the values of the files, or why they were refused.
     * @since 1.0.0
     */
    public suspend fun reload(): SectionReload = reading()

    override fun toString(): String = "ReloadableSection($id)"
}
