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

package com.davils.kortex.core.flags

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode

/**
 * Where the flags of a service are evaluated by default, as [FlagsBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property cell the cell of the instance, or `null`.
 * @property region the region of the instance, or `null`.
 * @property zone the zone of the instance, or `null`.
 * @since 1.0.0
 */
public class FlagsConfiguration internal constructor(
    public val cell: String?,
    public val region: String?,
    public val zone: String?,
) : Validatable {
    override fun ValidationScope.validate() {
        if (!isPlace(cell)) fail(::cell, PLACE, INVALID_PLACE)
        if (!isPlace(region)) fail(::region, PLACE, INVALID_PLACE)
        if (!isPlace(zone)) fail(::zone, PLACE, INVALID_PLACE)
    }

    private fun isPlace(name: String?): Boolean = name == null || LABEL.matches(name)

    override fun toString(): String =
        "FlagsConfiguration(cell=${cell.orEmpty()}, region=${region.orEmpty()}, zone=${zone.orEmpty()})"

    /**
     * The stable codes of the violations of the configuration.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * A cell, region or zone is not a label.
         *
         * @since 1.0.0
         */
        public val INVALID_PLACE: ViolationCode = ViolationCode("kortex.flags.invalid-place")

        private const val PLACE: String = "must be a label of up to 63 lowercase letters, digits and hyphens"
        private val LABEL: Regex = Regex("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?")
    }
}
