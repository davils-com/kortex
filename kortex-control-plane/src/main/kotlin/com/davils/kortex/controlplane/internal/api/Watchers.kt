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

package com.davils.kortex.controlplane.internal.api

import java.util.concurrent.ConcurrentHashMap

internal class Watchers(private val maxPerCaller: Int = MAX_PER_CALLER) {
    private val held: ConcurrentHashMap<String, Int> = ConcurrentHashMap()

    fun enter(caller: String): Boolean {
        var isAdmitted = false
        held.compute(caller) { _, count ->
            val current = count ?: 0
            isAdmitted = current < maxPerCaller
            val added = 1.takeIf { isAdmitted } ?: 0
            current + added
        }
        return isAdmitted
    }

    fun leave(caller: String) {
        held.computeIfPresent(caller) { _, count -> (count - 1).takeIf { left -> left > 0 } }
    }

    fun heldBy(caller: String): Int = held[caller] ?: 0

    companion object {
        const val MAX_PER_CALLER: Int = 16
    }
}
