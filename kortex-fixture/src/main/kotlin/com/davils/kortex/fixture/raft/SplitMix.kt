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

package com.davils.kortex.fixture.raft

import com.davils.kore.core.random.Entropy

private const val GAMMA: Long = -7_046_029_254_386_353_131L
private const val MIX_ONE: Long = -4_658_895_280_553_007_687L
private const val MIX_TWO: Long = -7_723_592_293_110_705_685L
private const val SHIFT_ONE: Int = 30
private const val SHIFT_TWO: Int = 27
private const val SHIFT_THREE: Int = 31

public class SplitMix(seed: Long) : Entropy {
    private var state: Long = seed

    override fun nextLong(): Long {
        state += GAMMA
        var mixed = state
        mixed = (mixed xor (mixed ushr SHIFT_ONE)) * MIX_ONE
        mixed = (mixed xor (mixed ushr SHIFT_TWO)) * MIX_TWO
        return mixed xor (mixed ushr SHIFT_THREE)
    }

    public fun chance(percent: Int): Boolean = nextInt(PERCENT) < percent

    public fun <T> shuffled(items: List<T>): List<T> {
        val shuffled = items.toMutableList()
        for (index in shuffled.indices.reversed()) {
            val other = nextInt(index + 1)
            val swapped = shuffled[index]
            shuffled[index] = shuffled[other]
            shuffled[other] = swapped
        }
        return shuffled
    }

    private companion object {
        private const val PERCENT: Int = 100
    }
}
