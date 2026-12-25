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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal class Strangers(private val hold: Duration = HOLD) {
    private val since: MutableMap<String, Instant> = mutableMapOf()

    fun planOf(slices: List<ControlPlaneEndpointSlice>, taking: Set<String>, now: Instant): Planned {
        since.keys.retainAll(slices.map { slice -> slice.origin.cell }.toSet())
        val (expired, held) = slices.partition { slice -> now - since.getOrPut(slice.origin.cell) { now } >= hold }
        val pruned = held.map { slice -> slice to slice.endpoints.filter { endpoint -> endpoint.instance in taking } }
        val (emptied, filled) = pruned.partition { (_, endpoints) -> endpoints.isEmpty() }
        val changed = filled.filter { (slice, endpoints) -> endpoints != slice.endpoints }
        return Planned(
            written = changed.map { (slice, endpoints) -> slice.copy(endpoints = endpoints) },
            dropped = expired + emptied.map { (slice, _) -> slice },
            overflow = 0,
        )
    }

    private companion object {
        private val HOLD: Duration = 2.minutes
    }
}
