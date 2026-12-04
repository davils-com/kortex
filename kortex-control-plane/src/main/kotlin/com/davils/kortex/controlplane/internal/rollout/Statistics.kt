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

import kotlin.math.ln
import kotlin.math.sqrt

private const val CENTRAL_LIMIT: Double = 0.97575
private const val HALF: Double = 0.5
private const val TAIL_FACTOR: Double = -2.0

private val CENTRAL_NUMERATOR: List<Double> = listOf(
    -3.969683028665376e+01,
    2.209460984245205e+02,
    -2.759285104469687e+02,
    1.383577518672690e+02,
    -3.066479806614716e+01,
    2.506628277459239e+00,
)
private val CENTRAL_DENOMINATOR: List<Double> = listOf(
    -5.447609879822406e+01,
    1.615858368580409e+02,
    -1.556989798598866e+02,
    6.680131188771972e+01,
    -1.328068155288572e+01,
    1.0,
)
private val TAIL_NUMERATOR: List<Double> = listOf(
    -7.784894002430293e-03,
    -3.223964580411365e-01,
    -2.400758277161838e+00,
    -2.549732539343734e+00,
    4.374664141464968e+00,
    2.938163982698783e+00,
)
private val TAIL_DENOMINATOR: List<Double> = listOf(
    7.784695709041462e-03,
    3.224671290700398e-01,
    2.445134137142996e+00,
    3.754408661907416e+00,
    1.0,
)

private fun List<Double>.at(x: Double): Double = fold(0.0) { total, coefficient -> total * x + coefficient }

internal fun quantileOfNormal(p: Double): Double {
    val central = p - HALF
    val squared = central * central
    val inCentre = CENTRAL_NUMERATOR.at(squared) * central / CENTRAL_DENOMINATOR.at(squared)
    val tail = sqrt(TAIL_FACTOR * ln(1.0 - p))
    val inTail = -TAIL_NUMERATOR.at(tail) / TAIL_DENOMINATOR.at(tail)
    return inCentre.takeIf { p <= CENTRAL_LIMIT } ?: inTail
}

internal fun isWorseBeyondChance(canary: Totals, stable: Totals, confidence: Double): Boolean {
    val pooled = (canary.errors + stable.errors).toDouble() / (canary.requests + stable.requests).coerceAtLeast(1L)
    val spread = sqrt(pooled * (1.0 - pooled) * (1.0 / canary.requests + 1.0 / stable.requests))
    val z = (canary.rate - stable.rate) / spread
    return spread > 0.0 && z > quantileOfNormal(confidence)
}
