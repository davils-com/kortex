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

package com.davils.kortex.core.configuration

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.krypt.core.SecretBytes
import com.davils.krypt.core.SecretText
import com.davils.krypt.core.encoding.Base64
import com.davils.krypt.core.encoding.Base64Alphabet
import com.davils.krypt.keystore.material.MaterialFailure
import com.davils.krypt.primitive.key.SecretKey

private const val FIELDS: Int = 2
private const val SEPARATOR: Char = ' '
private val ID: Regex = Regex("[a-z0-9][a-z0-9-]{0,62}")

/**
 * The symmetric keys of a service that lie outside its database, such as the one that encrypts what it stores.
 *
 * The text of a ring has one key per line, as its id, one space and its 32 bytes in Base64 of the URL alphabet without
 * padding. The first line is the [current] key, which protects everything new; the others only read what was protected
 * before. To rotate, an operator adds the new key at the end, waits until every instance knows it, moves it to the top
 * and removes the old one once nothing needs it.
 *
 * Immutable and thread-safe.
 *
 * @since 1.0.0
 */
public class KeyRing private constructor(private val keys: List<RingKey>) {
    /**
     * The key that protects everything new.
     *
     * @since 1.0.0
     */
    public val current: RingKey = keys.first()

    /**
     * The ids of the keys, the one of [current] first.
     *
     * @since 1.0.0
     */
    public val ids: List<String> get() = keys.map(RingKey::id)

    /**
     * Returns the key with [id].
     *
     * @param id the id.
     * @return the key, or `null` if the ring has none with it.
     * @since 1.0.0
     */
    public operator fun get(id: String): RingKey? = keys.firstOrNull { key -> key.id == id }

    /**
     * Compares the keys and their order.
     *
     * @param other the other object.
     * @return `true` if [other] has the same keys in the same order.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is KeyRing && keys == other.keys

    /**
     * Returns a hash of the ids.
     *
     * @return the hash.
     * @since 1.0.0
     */
    override fun hashCode(): Int = keys.hashCode()

    /**
     * Shows the ids, never the keys.
     *
     * @return the ring as text.
     * @since 1.0.0
     */
    override fun toString(): String = "KeyRing($ids)"

    /**
     * Reads the text of a ring.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The size of every key in bytes.
         *
         * @since 1.0.0
         */
        public const val KEY_BYTES: Int = 32

        /**
         * The most keys a ring has.
         *
         * @since 1.0.0
         */
        public const val MAX_KEYS: Int = 16

        /**
         * Reads the ring [text] describes; the caller still owns [text].
         *
         * @param text the text.
         * @return the ring, or [MaterialFailure.Malformed] if a line is no key, an id appears twice, or there is no key
         * or more than [MAX_KEYS].
         * @since 1.0.0
         */
        public fun parse(text: SecretText): Outcome<KeyRing, MaterialFailure> {
            val lines = text.reveal { characters -> characters.concatToString() }.lines()
            val keys = lines.take(MAX_KEYS + 1).mapNotNull(::keyOf)
            val isWhole = keys.size == lines.size && keys.size <= MAX_KEYS
            val isDistinct = keys.distinctBy(RingKey::id).size == keys.size
            val ring = keys.takeIf { isWhole && isDistinct }?.let(::KeyRing)
            return ring?.let { found -> Outcome.Success(found) } ?: Outcome.Failure(MaterialFailure.Malformed)
        }

        private fun keyOf(line: String): RingKey? {
            val fields = line.split(SEPARATOR)
            val id = fields.first().takeIf { name -> fields.size == FIELDS && ID.matches(name) } ?: return null
            val decoded = Base64.decode(text = fields.last(), alphabet = Base64Alphabet.Url, padding = false)
            val bytes = decoded.getOrNull()?.takeIf { found -> found.size == KEY_BYTES }
            return bytes?.let { found -> RingKey(id = id, key = SecretBytes.copyOf(found).use(SecretKey::of)) }
        }
    }
}
