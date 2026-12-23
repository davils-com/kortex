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

package com.davils.kortex.agent.internal

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.name.Labels
import com.davils.kollect.core.snapshot.FamilySnapshot
import com.davils.kollect.core.snapshot.HistogramPoint
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals

private const val REQUESTS: String = "kapi.server.requests"
private const val DURATION: String = "kapi.server.request.duration"
private const val REFUSED: String = "kortex.server.admission.refused"
private const val OUTCOME: String = "outcome"
private const val EXPOSURE: String = "exposure"
private const val LISTENER: String = "listener"
private const val REASON: String = "reason"
private const val SERVER_ERROR: String = "server_error"
private const val OVERLOAD: String = "overload"
private const val MAX_BOUNDS: Int = 24

private val unjudged: Set<String> = setOf("public", "bootstrap")

internal fun signalsOf(meters: MeterRegistry): ControlPlaneSignals {
    val families = meters.snapshot().families
    val served = sumsOf(families, REQUESTS).filter { point -> labelOf(point.labels, EXPOSURE) !in unjudged }
    val errors = served.filter { point -> labelOf(point.labels, OUTCOME) == SERVER_ERROR }
    val refused = sumsOf(families, REFUSED).filter { point ->
        labelOf(point.labels, LISTENER) !in unjudged && labelOf(point.labels, REASON) == OVERLOAD
    }
    val shed = refused.sumOf { point -> point.value }.toLong()
    val timed = families.firstOrNull { family -> family.descriptor.name.value == DURATION }
    val bounds = timed?.run { descriptor.bounds }?.values.orEmpty()
    val counts = timed?.let(::countsOf).orEmpty()
    val isUsable = bounds.size in 1..MAX_BOUNDS && counts.size == bounds.size + 1
    return ControlPlaneSignals(
        requests = (served.sumOf { point -> point.value }.toLong() - shed).coerceAtLeast(0L),
        errors = (errors.sumOf { point -> point.value }.toLong() - shed).coerceAtLeast(0L),
        latencyBounds = bounds.takeIf { isUsable },
        latencyCounts = counts.takeIf { isUsable },
    )
}

private fun sumsOf(families: List<FamilySnapshot>, name: String): List<SumPoint> {
    val named = families.filter { family -> family.descriptor.name.value == name }
    return named.flatMap { family -> family.points.filterIsInstance<SumPoint>() }
}

private fun countsOf(family: FamilySnapshot): List<Long> {
    val points = family.points.filterIsInstance<HistogramPoint>()
    val judged = points.filter { point -> labelOf(point.labels, EXPOSURE) !in unjudged }
    val buckets = judged.map { point -> point.bucketCounts }
    val summed = buckets.reduceOrNull { total, next -> total.zip(next) { mine, theirs -> mine + theirs } }
    return summed.orEmpty()
}

private fun labelOf(labels: Labels, key: String): String? {
    val index = labels.keys.indexOfFirst { found -> found.value == key }
    return labels.values.getOrNull(index)
}
