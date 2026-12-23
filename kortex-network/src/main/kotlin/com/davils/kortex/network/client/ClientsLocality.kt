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

package com.davils.kortex.network.client

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlinx.serialization.Serializable

private const val DEFAULT: String = "default"

/**
 * The locality of the clients in the section `clients`, as a [LocalityBuilder] reads it; a property that is absent
 * keeps its default.
 *
 * ```yaml
 * clients:
 *   locality:
 *     overprovisioning: 1.2
 *     isCrossRegion: true
 * ```
 *
 * The bounds are checked when the section is applied.
 *
 * @property mode whether the clients route by locality.
 * @property overprovisioning how much more than its healthy share a tier takes.
 * @property panicThreshold the healthy share below which every allowed endpoint takes calls.
 * @property minZoneEndpoints the endpoints the own zone needs to be a tier of its own.
 * @property isCrossRegion whether endpoints of other regions take calls.
 * @since 1.0.0
 */
@Serializable
public class ClientsLocality(
    public val mode: LocalityMode? = null,
    public val overprovisioning: Double? = null,
    public val panicThreshold: Double? = null,
    public val minZoneEndpoints: Int? = null,
    public val isCrossRegion: Boolean? = null,
) : Validatable {
    private val named: List<Pair<String, Any?>>
        get() = listOf(
            "mode" to mode,
            "overprovisioning" to overprovisioning,
            "panicThreshold" to panicThreshold,
            "minZoneEndpoints" to minZoneEndpoints,
            "isCrossRegion" to isCrossRegion,
        )

    override fun ValidationScope.validate() {
        val builder = LocalityBuilder()
        applyTo(builder)
        builder.validate().errors.forEach { violation ->
            fail(
                "${violation.path} ${violation.message}",
                violation.code,
            )
        }
    }

    internal fun applyTo(builder: LocalityBuilder) {
        mode?.let { found -> builder.mode = found }
        overprovisioning?.let { found -> builder.overprovisioning = found }
        panicThreshold?.let { found -> builder.panicThreshold = found }
        minZoneEndpoints?.let { found -> builder.minZoneEndpoints = found }
        isCrossRegion?.let { found -> builder.isCrossRegion = found }
    }

    override fun equals(other: Any?): Boolean = other is ClientsLocality && named == other.named

    override fun hashCode(): Int = named.hashCode()

    override fun toString(): String {
        val shown = named.joinToString { (name, value) -> "$name=${value ?: DEFAULT}" }
        return "ClientsLocality($shown)"
    }
}
