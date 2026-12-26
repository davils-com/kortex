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

import com.davils.kortex.network.client.Endpoint

internal class CellDestinations(
    val all: List<Endpoint>,
    val canary: List<Endpoint> = emptyList(),
    val weight: Int? = null,
) {
    private val stable: List<Endpoint> = all.filterNot { endpoint -> endpoint in canary }

    val share: Double? = weight?.let { basisPoints -> basisPoints / ALL }

    fun chosen(draw: Double): List<Endpoint> {
        val drawn = share ?: return all
        val isCanary = draw < drawn && canary.isNotEmpty()
        return canary.takeIf { isCanary } ?: stable.ifEmpty { all }
    }

    private companion object {
        private const val ALL: Double = 10_000.0
    }
}
