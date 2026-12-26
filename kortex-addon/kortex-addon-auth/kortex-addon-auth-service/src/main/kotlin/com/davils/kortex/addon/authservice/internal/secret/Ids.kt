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

package com.davils.kortex.addon.authservice.internal.secret

import com.davils.krypt.core.RandomSource
import kotlin.uuid.Uuid

private const val VERSION_INDEX: Int = 6
private const val VARIANT_INDEX: Int = 8
private const val VERSION_MASK: Int = 0x0F
private const val VERSION: Int = 0x40
private const val VARIANT_MASK: Int = 0x3F
private const val VARIANT: Int = 0x80

internal class Ids(private val random: RandomSource) {
    fun next(): Uuid {
        val bytes = random.bytes(Uuid.SIZE_BYTES)
        bytes[VERSION_INDEX] = (bytes[VERSION_INDEX].toInt() and VERSION_MASK or VERSION).toByte()
        bytes[VARIANT_INDEX] = (bytes[VARIANT_INDEX].toInt() and VARIANT_MASK or VARIANT).toByte()
        return Uuid.fromByteArray(bytes)
    }
}
