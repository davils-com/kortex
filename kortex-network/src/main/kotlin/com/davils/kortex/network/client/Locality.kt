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

/**
 * How the clients route by the zone, cell and region of the endpoints of a service, as the [Discovery] names them
 * and its own place.
 *
 * The endpoints fall into tiers: those of the own zone in the own cell, those of the own cell, those of the own
 * region, and those of other regions, which take calls only with [isCrossRegion]. An endpoint or a caller that names
 * no cell or region counts as being in the own one. The tier of the own zone joins that of the own cell while it has
 * fewer than [minZoneEndpoints] endpoints. Each tier takes the share of the calls its healthy endpoints carry,
 * stretched by [overprovisioning], and the next tier takes what is left, so that a zone with a few ejected endpoints
 * still serves its own calls. Once fewer than [panicThreshold] of all allowed endpoints are healthy, the calls go to
 * every allowed endpoint, ejected ones included, rather than overload the few that are left. Endpoints on the same host
 * that are preferred keep their calls while one of them is healthy, and hand them to the mesh otherwise.
 *
 * Immutable and thread-safe.
 *
 * @property mode whether the clients route by locality.
 * @property overprovisioning how much more than its healthy share a tier takes, from 1 to
 *   [LocalityBuilder.MAX_OVERPROVISIONING].
 * @property panicThreshold the healthy share below which every allowed endpoint takes calls, from 0 to 1.
 * @property minZoneEndpoints the endpoints the own zone needs to be a tier of its own, from 1 to
 *   [LocalityBuilder.MAX_ZONE_ENDPOINTS].
 * @property isCrossRegion whether endpoints of other regions take calls.
 * @since 1.0.0
 */
public class Locality internal constructor(
    public val mode: LocalityMode,
    public val overprovisioning: Double,
    public val panicThreshold: Double,
    public val minZoneEndpoints: Int,
    public val isCrossRegion: Boolean,
) : Validatable {
    private val facts: List<Any> get() = listOf(mode, overprovisioning, panicThreshold, minZoneEndpoints, isCrossRegion)

    override fun ValidationScope.validate() {
        if (overprovisioning !in 1.0..LocalityBuilder.MAX_OVERPROVISIONING) {
            fail(::overprovisioning, OVERPROVISIONING_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
        if (panicThreshold !in 0.0..1.0) fail(::panicThreshold, "must be between 0 and 1", ViolationCodes.OUT_OF_RANGE)
        if (minZoneEndpoints !in 1..LocalityBuilder.MAX_ZONE_ENDPOINTS) {
            fail(::minZoneEndpoints, ZONE_ENDPOINTS_MESSAGE, ViolationCodes.OUT_OF_RANGE)
        }
    }

    override fun equals(other: Any?): Boolean = other is Locality && facts == other.facts

    override fun hashCode(): Int = facts.hashCode()

    override fun toString(): String =
        "Locality($mode, overprovisioning=$overprovisioning, panicThreshold=$panicThreshold, " +
            "minZoneEndpoints=$minZoneEndpoints, isCrossRegion=$isCrossRegion)"

    internal companion object {
        private const val OVERPROVISIONING_MESSAGE: String =
            "must be between 1 and ${LocalityBuilder.MAX_OVERPROVISIONING}"
        private const val ZONE_ENDPOINTS_MESSAGE: String =
            "must be between 1 and ${LocalityBuilder.MAX_ZONE_ENDPOINTS}"

        val DEFAULT: Locality = Locality(
            mode = LocalityMode.Prefer,
            overprovisioning = LocalityBuilder.DEFAULT_OVERPROVISIONING,
            panicThreshold = LocalityBuilder.DEFAULT_PANIC_THRESHOLD,
            minZoneEndpoints = LocalityBuilder.DEFAULT_ZONE_ENDPOINTS,
            isCrossRegion = false,
        )
    }
}
