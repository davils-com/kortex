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

package com.davils.kortex.controlplane.internal.rollout

import com.davils.kortex.controlplane.api.model.ControlPlaneSignals

internal class Totals(
    val requests: Long,
    val errors: Long,
    val bounds: List<Double> = emptyList(),
    val latencies: List<Long> = emptyList(),
) {
    val rate: Double get() = errors.toDouble() / requests.coerceAtLeast(1L)

    fun latencyAt(percentile: Double): Double? {
        val total = latencies.sum()
        val isMeasurable = total > 0L && bounds.isNotEmpty() && latencies.size == bounds.size + 1
        if (!isMeasurable) return null
        val rank = percentile * total
        val cumulative = listOf(0L) + latencies.runningReduce(Long::plus)
        val index = cumulative.drop(1).indexOfFirst { reached -> reached >= rank }
        val edges = listOf(0.0) + bounds + bounds.last()
        val lower = edges[index]
        val upper = edges[index + 1]
        val fraction = (rank - cumulative[index]) / latencies[index]
        return lower + (upper - lower) * fraction
    }

    operator fun plus(other: Totals): Totals {
        val isEmpty = latencies.isEmpty()
        val isSame = other.bounds == bounds
        val summed = latencies.zip(other.latencies) { mine, theirs -> mine + theirs }.takeIf { isSame }
        return Totals(
            requests = requests + other.requests,
            errors = errors + other.errors,
            bounds = other.bounds.takeIf { isEmpty } ?: bounds.takeIf { isSame }.orEmpty(),
            latencies = other.latencies.takeIf { isEmpty } ?: summed.orEmpty(),
        )
    }

    companion object {
        val NONE: Totals = Totals(requests = 0L, errors = 0L)
    }
}

internal fun deltaOf(current: ControlPlaneSignals?, before: ControlPlaneSignals?): Totals {
    val now = current ?: return Totals.NONE
    val isGrown = before != null && before.requests <= now.requests && before.errors <= now.errors
    val start = before.takeIf { isGrown } ?: ControlPlaneSignals(requests = 0L, errors = 0L)
    val latest = now.latencyCounts.orEmpty()
    val earlier = start.latencyCounts.orEmpty()
    val isComparable = start.latencyBounds == now.latencyBounds && earlier.size == latest.size
    val latencies = latest.zip(earlier) { after, prior -> (after - prior).coerceAtLeast(0L) }
    return Totals(
        requests = now.requests - start.requests,
        errors = now.errors - start.errors,
        bounds = now.latencyBounds.orEmpty(),
        latencies = latencies.takeIf { isComparable } ?: latest,
    )
}
