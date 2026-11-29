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

import com.davils.kortex.store.KeyRange
import kotlinx.io.bytestring.ByteString

private const val LAST_BYTE: Byte = -1

internal class Bounds(val start: ByteString, val end: ByteString?) {
    fun contains(key: ByteString): Boolean {
        val isAfterStart = compareBytes(left = start, right = key) <= 0
        return isAfterStart && (end == null || compareBytes(left = key, right = end) < 0)
    }

    fun covers(other: Bounds): Boolean {
        val isStartCovered = compareBytes(left = start, right = other.start) <= 0
        val otherEnd = other.end
        val isWithinEnd = otherEnd != null && end != null && compareBytes(left = otherEnd, right = end) <= 0
        val isEndCovered = end == null || isWithinEnd
        return isStartCovered && isEndCovered
    }
}

internal fun KeyRange.bounds(): Bounds = when (this) {
    is KeyRange.Single -> Bounds(start = key.bytes, end = successorOf(key.bytes))
    is KeyRange.Prefix -> Bounds(start = prefix.bytes, end = prefixEndOf(prefix.bytes))
    is KeyRange.Between -> Bounds(start = start.bytes, end = end.bytes)
    is KeyRange.From -> Bounds(start = start.bytes, end = null)
    KeyRange.All -> Bounds(start = ByteString(), end = null)
}

private fun successorOf(key: ByteString): ByteString = ByteString(key.toByteArray() + 0.toByte())

private fun prefixEndOf(prefix: ByteString): ByteString? {
    val bytes = prefix.toByteArray()
    val last = bytes.indexOfLast { byte -> byte != LAST_BYTE }
    if (last < 0) return null
    val end = bytes.copyOf(last + 1)
    end[last] = (end[last] + 1).toByte()
    return ByteString(end)
}
