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

package com.davils.kortex.core.tuning.internal

import com.davils.kortex.core.tuning.RemotePatch

internal class AcceptedPatches private constructor(private val byPosition: Map<Int, RemotePatch>) {
    val isEmpty: Boolean get() = byPosition.isEmpty()

    val patches: List<RemotePatch>
        get() {
            val positions = byPosition.keys.sorted()
            return positions.mapNotNull(byPosition::get)
        }

    fun with(layer: PatchLayer, patch: RemotePatch?): AcceptedPatches {
        val others = byPosition - layer.position
        val added = patch?.let { found -> others + (layer.position to found) }
        return AcceptedPatches(added ?: others)
    }

    companion object {
        val None: AcceptedPatches = AcceptedPatches(emptyMap())
    }
}
