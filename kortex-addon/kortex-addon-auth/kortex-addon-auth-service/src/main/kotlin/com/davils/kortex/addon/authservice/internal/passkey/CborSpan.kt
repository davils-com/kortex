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

package com.davils.kortex.addon.authservice.internal.passkey

import kotlinx.io.bytestring.ByteString

private const val MAJOR_SHIFT: Int = 5
private const val INFO_MASK: Int = 0x1f
private const val DIRECT: Int = 24
private const val BYTES: Int = 2
private const val TEXT: Int = 3
private const val ARRAY: Int = 4
private const val MAP: Int = 5
private const val TAG: Int = 6
private val lengths: List<Int> = List(DIRECT) { 0 } + listOf(1, 2, 4, 8)
private val strings: Set<Int> = setOf(BYTES, TEXT)
private val members: Map<Int, Long> = mapOf(ARRAY to 1, MAP to 2)

internal class CborSpan(private val bytes: ByteString) {
    fun end(start: Int): Int? {
        var position = start.toLong()
        var pending = 1L
        while (pending > 0) {
            val head = headAt(position) ?: return null
            position += head.size
            pending += head.children - 1
        }
        return position.toInt().takeIf { position <= bytes.size }
    }

    private fun headAt(position: Long): Head? {
        if (position !in 0..<bytes.size) return null
        val first = BigEndian(bytes).byte(position.toInt())
        val major = first shr MAJOR_SHIFT
        val info = first and INFO_MASK
        val extra = lengths.getOrNull(info) ?: Int.MAX_VALUE
        val isWhole = position + extra < bytes.size
        val number = info.toLong().takeIf { extra == 0 || !isWhole }
            ?: BigEndian(bytes).number(start = position.toInt() + 1, length = extra)
        val counted = number.takeIf { major in BYTES..MAP } ?: 0
        return headOf(major = major, extra = extra, counted = counted).takeIf { isWhole && counted in 0..bytes.size }
    }

    private fun headOf(major: Int, extra: Int, counted: Long): Head {
        val content = counted.takeIf { major in strings } ?: 0
        val tagged = 1L.takeIf { major == TAG } ?: 0
        return Head(size = 1L + extra + content, children = counted * members.getOrDefault(major, 0) + tagged)
    }

    private class Head(val size: Long, val children: Long)
}
