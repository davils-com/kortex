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

package com.davils.kortex.store

import com.davils.kortex.store.internal.compareBytes
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

/**
 * A key of the store: between 1 and [Limits.MAX_KEY_BYTES] bytes, ordered byte by byte as unsigned numbers.
 *
 * Its `toString` shows only its size, because a key may carry what must not reach a log.
 *
 * @property bytes the bytes of the key.
 * @throws IllegalArgumentException when [bytes] is empty or longer than [Limits.MAX_KEY_BYTES].
 * @since 1.0.0
 */
@JvmInline
public value class Key(public val bytes: ByteString) : Comparable<Key> {
    init {
        require(isFitting(bytes)) { "A key has between 1 and ${Limits.MAX_KEY_BYTES} bytes, but had ${bytes.size}" }
    }

    override fun compareTo(other: Key): Int = compareBytes(left = bytes, right = other.bytes)

    override fun toString(): String = "Key(${bytes.size} bytes)"

    /**
     * Makes keys.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Returns the key of the UTF-8 bytes of [text].
         *
         * @param text the text.
         * @return the key.
         * @throws IllegalArgumentException when [text] is empty or its bytes are longer than [Limits.MAX_KEY_BYTES].
         * @since 1.0.0
         */
        public fun of(text: String): Key = Key(text.encodeToByteString())

        /**
         * Returns the key of [bytes], or null when they are empty or longer than [Limits.MAX_KEY_BYTES].
         *
         * @param bytes the bytes, which may come from a peer.
         * @return the key, or null.
         * @since 1.0.0
         */
        public fun ofOrNull(bytes: ByteString): Key? = bytes.takeIf(::isFitting)?.let(::Key)

        private fun isFitting(bytes: ByteString): Boolean = bytes.size in 1..Limits.MAX_KEY_BYTES
    }
}
