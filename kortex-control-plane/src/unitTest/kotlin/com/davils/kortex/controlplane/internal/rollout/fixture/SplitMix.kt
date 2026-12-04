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

package com.davils.kortex.controlplane.internal.rollout.fixture

private const val GOLDEN: Long = -0x61c8864680b583ebL
private const val FIRST_MIX: Long = -0x40a7b892e31b1a47L
private const val SECOND_MIX: Long = -0x6b2fb644ecceee15L
private const val FIRST_SHIFT: Int = 30
private const val SECOND_SHIFT: Int = 27
private const val LAST_SHIFT: Int = 31
private const val MANTISSA_SHIFT: Int = 11
private const val MANTISSA_SCALE: Double = 1.0 / (1L shl 53)

internal class SplitMix(seed: Long) {
    private var state: Long = seed

    fun nextDouble(): Double = (nextLong() ushr MANTISSA_SHIFT) * MANTISSA_SCALE

    fun countOf(trials: Long, probability: Double): Long {
        var hits = 0L
        repeat(trials.toInt()) { _ -> if (nextDouble() < probability) hits += 1 }
        return hits
    }

    private fun nextLong(): Long {
        state += GOLDEN
        var mixed = state
        mixed = (mixed xor (mixed ushr FIRST_SHIFT)) * FIRST_MIX
        mixed = (mixed xor (mixed ushr SECOND_SHIFT)) * SECOND_MIX
        return mixed xor (mixed ushr LAST_SHIFT)
    }
}
