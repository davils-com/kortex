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

package com.davils.kortex.core.launch

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.collection.immutableList
import kotlinx.serialization.json.JsonObject

/**
 * What a [ReloadableSection] found when it read its files again.
 *
 * @since 1.0.0
 */
@DavilsInternal
public sealed interface SectionReload {
    /**
     * The files are valid.
     *
     * @property values the effective values of the section with every secret masked.
     * @property isRestartNeeded whether a secret or a value marked `@RequiresRestart` differs from the one the service
     * started with, which only the next start takes over.
     * @since 1.0.0
     */
    public class Current(public val values: JsonObject, public val isRestartNeeded: Boolean) : SectionReload {
        override fun toString(): String = "Current(isRestartNeeded=$isRestartNeeded)"
    }

    /**
     * The files are not valid or could not be read, so that the last good values stay.
     *
     * @param problems the places the section refused, each with its code and never with a value.
     * @since 1.0.0
     */
    public class Refused(problems: List<String>) : SectionReload {
        /**
         * The places the section refused, each with its code and never with a value.
         *
         * @since 1.0.0
         */
        public val problems: List<String> = problems.immutableList()

        override fun toString(): String = "Refused(problems=$problems)"
    }
}
