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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals

internal class Totals(
    val requests: Long,
    val errors: Long,
    val bounds: List<Double> = emptyList(),
    val latencies: List<Long> = emptyList(),
) {
    val rate: Double get() = errors.toDouble() / requests.coerceAtLeast(1L)

    fun latencyAt(percentile: Double): Double? {
        val counts = latencies.map(Long::toDouble)
        val total = counts.sum()
        val isMeasurable = total > 0.0 && bounds.isNotEmpty() && latencies.size == bounds.size + 1
        if (!isMeasurable) return null
        val rank = percentile * total
        val cumulative = listOf(0.0) + counts.runningReduce(Double::plus)
        val ends = cumulative.drop(1)
        val index = ends.indexOfFirst { reached -> reached >= rank }.coerceAtLeast(0)
        return interpolated(index = index, rank = rank, cumulative = cumulative)
    }

    private fun interpolated(index: Int, rank: Double, cumulative: List<Double>): Double {
        val edges = listOf(0.0) + bounds + bounds.last()
        val lower = edges[index]
        val upper = edges[index + 1]
        val fraction = (rank - cumulative[index]) / latencies[index]
        return lower + (upper - lower) * fraction
    }

    companion object {
        val NONE: Totals = Totals(requests = 0L, errors = 0L)
    }
}

internal fun totalOf(parts: List<Totals>): Totals {
    val measured = parts.filter { part -> part.latencies.isNotEmpty() && part.latencies.size == part.bounds.size + 1 }
    val alike = measured.groupBy { part -> part.bounds }.values
    val mostSeen = compareBy<List<Totals>>({ same -> same.size }, { same -> saturated(same.map(Totals::requests)) })
    val chosen = alike.maxWithOrNull(mostSeen).orEmpty()
    val latencies = chosen.map { part -> part.latencies }
    return Totals(
        requests = saturated(parts.map(Totals::requests)),
        errors = saturated(parts.map(Totals::errors)),
        bounds = chosen.firstOrNull()?.bounds.orEmpty(),
        latencies = latencies.reduceOrNull { sum, next -> sum.zip(next, ::saturated) }.orEmpty(),
    )
}

internal fun deltaOf(current: ControlPlaneSignals?, before: ControlPlaneSignals?): Totals {
    if (current == null || before == null) return Totals.NONE
    return grownOf(now = current, before = before)
}

private fun grownOf(now: ControlPlaneSignals, before: ControlPlaneSignals): Totals {
    val isGrown = before.requests <= now.requests && before.errors <= now.errors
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

private fun saturated(values: List<Long>): Long = values.fold(0L, ::saturated)

private fun saturated(first: Long, second: Long): Long {
    val sum = first + second
    val isOverflown = first > 0L && second > 0L && sum < 0L
    return Long.MAX_VALUE.takeIf { isOverflown } ?: sum
}
