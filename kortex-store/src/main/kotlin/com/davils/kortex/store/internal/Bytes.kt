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

package com.davils.kortex.store.internal

import kotlinx.io.bytestring.ByteString

private const val UNSIGNED: Int = 0xff

internal fun compareBytes(left: ByteString, right: ByteString): Int {
    val shared = minOf(a = left.size, b = right.size)
    val differing = (0 until shared).firstOrNull { index -> left[index] != right[index] }
    val byLength = left.size - right.size
    return differing?.let { index -> unsignedOf(left[index]) - unsignedOf(right[index]) } ?: byLength
}

private fun unsignedOf(byte: Byte): Int = byte.toInt() and UNSIGNED
