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
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.bind
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.numericDouble
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.positiveLong
import io.kotest.property.checkAll
import kotlin.math.nextUp

private const val MOST_BOUNDS: Int = 24
private const val MOST_COUNTS: Int = 25
private const val FAR_BOUND: Double = Double.MAX_VALUE
private const val DAY: Double = 86_400.0
private const val LOWEST_PERCENTILE: Double = 0.5
private const val HIGHEST_PERCENTILE: Double = 0.999

private val counts: Arb<Long> = Arb.choice(
    Arb.long(0L..Long.MAX_VALUE),
    Arb.constant(Long.MAX_VALUE),
    Arb.positiveLong(),
)

private val signals: Arb<ControlPlaneSignals> = Arb.bind(
    genA = counts,
    genB = counts,
    genC = Arb.list(Arb.numericDouble(min = -FAR_BOUND, max = FAR_BOUND), 0..MOST_BOUNDS).orNull(),
    genD = Arb.list(counts, 0..MOST_COUNTS).orNull(),
) { requests, errors, bounds, latencies ->
    ControlPlaneSignals(requests = requests, errors = errors, latencyBounds = bounds, latencyCounts = latencies)
}

private fun measured(bounds: List<Double>): ControlPlaneSignals = ControlPlaneSignals(
    requests = 2,
    errors = 0,
    latencyBounds = bounds,
    latencyCounts = List(bounds.size + 1) { 1L },
)

class SignalsTest : FunSpec({
    context("the signals of instances, as hostile as the schema lets them be") {
        test("add up without overflow and give a percentile or none, never a failure") {
            checkAll(
                genA = signals.orNull(),
                genB = signals.orNull(),
                genC = signals.orNull(),
                genD = Arb.numericDouble(min = LOWEST_PERCENTILE, max = HIGHEST_PERCENTILE),
            ) {
                    current,
                    before,
                    other,
                    percentile,
                ->
                val usable = listOf(current to before, other to null, current to null).map { (now, prior) ->
                    deltaOf(current = now?.let(::usableOf), before = prior?.let(::usableOf))
                }
                val sum = totalOf(usable)
                sum.requests shouldBeGreaterThanOrEqual 0L
                sum.errors shouldBeGreaterThanOrEqual 0L
                val latency = sum.latencyAt(percentile)
                (latency == null || latency.isFinite()).shouldBeTrue()
            }
        }
    }

    context("the latencies an instance reports") {
        test("are kept when their bounds ascend from zero to a day and dropped with one bound out of order") {
            val kept = measured(listOf(0.0, DAY))
            usableOf(kept) shouldBe kept
            val unusable = listOf(
                measured(listOf(-Double.MAX_VALUE, Double.MAX_VALUE)),
                measured(listOf(-1.0, 1.0)),
                measured(listOf(1.0, 1.0)),
                measured(listOf(1.0, DAY.nextUp())),
                measured(listOf(0.0, DAY)).copy(latencyCounts = listOf(1L)),
                measured(listOf(0.0, DAY)).copy(latencyCounts = listOf(1L, -1L, 1L)),
            )
            unusable.map { signals -> usableOf(signals).latencyBounds } shouldBe unusable.map { null }
            unusable.map { signals -> usableOf(signals).requests } shouldBe unusable.map { 2L }
        }

        test("never count more errors than calls") {
            usableOf(ControlPlaneSignals(requests = 1, errors = 2)).errors shouldBe 1L
        }
    }
})
