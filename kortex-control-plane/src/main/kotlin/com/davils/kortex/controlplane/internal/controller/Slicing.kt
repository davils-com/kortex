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

import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import java.security.MessageDigest

internal object Slicing {
    const val PER_SLICE: Int = 256
    const val MAX_SLICES: Int = 64
    private const val NAME_PREFIX: Int = 48
    private const val DIGEST_CHARS: Int = 8
    private const val IMPORTED_PREFIX: Int = 43
    private const val IMPORTED_DIGEST_CHARS: Int = 12
    private const val IMPORTED: Char = 'p'
    private const val INDEX_DIGITS: Int = 3
    private const val HALF: Int = 2
    private const val SEPARATOR: Char = '-'

    fun nameOf(cell: String, service: String, index: Int): String {
        val hex = digestOf(cell, service).take(DIGEST_CHARS)
        return "${service.take(NAME_PREFIX)}$SEPARATOR$hex$SEPARATOR${numberOf(index)}"
    }

    fun importedNameOf(cell: String, service: String, index: Int): String {
        val hex = digestOf(cell, service).take(IMPORTED_DIGEST_CHARS)
        return "${service.take(IMPORTED_PREFIX)}$SEPARATOR$hex$SEPARATOR$IMPORTED${numberOf(index)}"
    }

    private fun digestOf(cell: String, service: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest("$cell|$service".encodeToByteArray()).toHexString()
    }

    private fun numberOf(index: Int): String = index.toString().padStart(INDEX_DIGITS, '0')

    fun indexOf(name: String): Int? = name.substringAfterLast(SEPARATOR).toIntOrNull()

    fun pack(
        previous: List<List<String>>,
        desired: List<ControlPlaneSliceEndpoint>,
        perSlice: Int = PER_SLICE,
        maxSlices: Int = MAX_SLICES,
    ): Packed {
        val byName = desired.associateBy { endpoint -> endpoint.instance }
        val kept = previous.map { names -> names.mapNotNull(byName::get) }
        val flat = kept.flatten()
        val placed = flat.map { endpoint -> endpoint.instance }.toSet()
        val needed = (desired.size + perSlice - 1) / perSlice
        val isSparse = kept.size > needed && desired.size * HALF < kept.size * perSlice
        val start = kept.takeUnless { isSparse }.orEmpty()
        val fresh = desired.filter { endpoint -> endpoint.instance !in placed }
        val pending = (fresh.takeUnless { isSparse } ?: desired).sortedBy { endpoint -> endpoint.instance }
        val slots = start.map { endpoints -> endpoints.toMutableList() }.toMutableList()
        var overflow = 0
        pending.forEach { endpoint ->
            val open = slots.firstOrNull { slot -> slot.size < perSlice }
            val target = open ?: mutableListOf<ControlPlaneSliceEndpoint>().takeIf { slots.size < maxSlices }
            if (target == null) overflow += 1
            if (target != null && open == null) slots += target
            target?.add(endpoint)
        }
        return Packed(slices = slots.map { slot -> slot.toList() }, overflow = overflow)
    }
}
