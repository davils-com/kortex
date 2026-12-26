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

internal class Destinations(val cells: List<CellDestinations>) {
    val all: List<Endpoint> = cells.flatMap { cell -> cell.all }

    private val bounds: List<Double> = boundsOf(cells)
    private val offers: List<List<Endpoint>> = bounds.map { draw -> cells.flatMap { cell -> cell.chosen(draw) } }

    fun chosen(draw: Double): List<Endpoint> = offers[bounds.indexOfLast { bound -> bound <= draw }.coerceAtLeast(0)]

    private companion object {
        private fun boundsOf(cells: List<CellDestinations>): List<Double> {
            val shares = cells.mapNotNull { cell -> cell.share }
            return (shares.filter { share -> share > 0.0 && share < 1.0 } + 0.0).distinct().sorted()
        }
    }
}
