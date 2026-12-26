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

package com.davils.kortex.network.client.internal

import com.davils.kortex.network.client.Endpoint

internal const val ZONE_TIER: Int = 0
internal const val CELL_TIER: Int = 1
internal const val REGION_TIER: Int = 2
internal const val FAR_TIER: Int = 3

internal fun tierOf(endpoint: Endpoint, place: Place): Int {
    val mesh = endpoint as? Endpoint.Mesh ?: return ZONE_TIER
    val isSameCell = isSame(theirs = mesh.cell, mine = place.cell)
    val isSameRegion = isSameCell || isSame(theirs = mesh.region, mine = place.region)
    val isSameZone = isSameCell && place.zone != null && mesh.zone == place.zone
    val index = listOf(isSameZone, isSameCell, isSameRegion).indexOf(true)
    return index.takeIf { found -> found >= 0 } ?: FAR_TIER
}

internal fun weightOf(endpoint: Endpoint): Int = (endpoint as? Endpoint.Mesh)?.weight ?: 1

private fun placeOf(endpoint: Endpoint.Mesh?): List<String?> = listOf(endpoint?.zone, endpoint?.cell, endpoint?.region)

internal fun isSteeredAlike(one: Endpoint, other: Endpoint): Boolean {
    val isPlacedAlike = placeOf(one as? Endpoint.Mesh) == placeOf(other as? Endpoint.Mesh)
    return isPlacedAlike && weightOf(one) == weightOf(other) && one.isStale == other.isStale
}

internal fun shareOf(healthy: Int, total: Int, overprovisioning: Double): Double {
    val health = healthy.toDouble() / total.coerceAtLeast(1)
    return (health * overprovisioning).coerceAtMost(1.0)
}

internal fun loadsOf(shares: DoubleArray): DoubleArray {
    var taken = 0.0
    return DoubleArray(shares.size) { index ->
        val load = shares[index].coerceAtMost(1.0 - taken)
        taken += load
        load
    }
}

internal fun tierAt(loads: DoubleArray, draw: Double): Int? {
    val total = loads.sum()
    val point = draw * total
    var reached = 0.0
    val index = loads.indexOfFirst { load ->
        reached += load
        point < reached
    }
    return index.takeIf { found -> found >= 0 && total > 0.0 }
}

private fun isSame(theirs: String?, mine: String?): Boolean = theirs == null || mine == null || theirs == mine
