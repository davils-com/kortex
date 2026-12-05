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
import kotlinx.serialization.Serializable

/**
 * The section `flags` of the configuration of a service: where its flags are evaluated by default, turned into the
 * configuration of [Flags] by [FlagsSection].
 *
 * ```yaml
 * flags:
 *   cell: cell-a
 *   region: eu-central
 *   zone: zone-a
 * ```
 *
 * Immutable and thread-safe.
 *
 * @property cell the cell of the instance, or `null`.
 * @property region the region of the instance, or `null`.
 * @property zone the zone of the instance, or `null`.
 * @since 1.0.0
 */
@Serializable
public class FlagsModel(
    public val cell: String? = null,
    public val region: String? = null,
    public val zone: String? = null,
) : Validatable {
    private val facts: List<String?> get() = listOf(cell, region, zone)

    /**
     * Requires every place to be a label of up to 63 lowercase letters, digits and hyphens.
     *
     * @since 1.0.0
     */
    override fun ValidationScope.validate() {
        with(FlagsConfiguration(cell = cell, region = region, zone = zone)) { validate() }
    }

    /**
     * Compares the section.
     *
     * @param other the other object.
     * @return `true` if [other] is the same section.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is FlagsModel && facts == other.facts

    /**
     * Hashes the section.
     *
     * @return the hash code.
     * @since 1.0.0
     */
    override fun hashCode(): Int = facts.hashCode()

    /**
     * Shows the section.
     *
     * @return the section as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "FlagsModel(cell=${cell.orEmpty()}, region=${region.orEmpty()}, zone=${zone.orEmpty()})"
}
