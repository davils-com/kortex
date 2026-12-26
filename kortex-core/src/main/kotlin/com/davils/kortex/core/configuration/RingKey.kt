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

import com.davils.krypt.primitive.key.SecretKey

/**
 * One key of a [KeyRing], with the id that is stored next to everything it protects.
 *
 * @property id the id, which is no secret.
 * @property key the key.
 * @since 1.0.0
 */
public class RingKey internal constructor(public val id: String, public val key: SecretKey) {
    /**
     * Compares the ids and, in constant time, the keys.
     *
     * @param other the other object.
     * @return `true` if [other] has the same id and the same key.
     * @since 1.0.0
     */
    override fun equals(other: Any?): Boolean = other is RingKey && id == other.id && key == other.key

    /**
     * Returns a hash of the id and the size of the key.
     *
     * @return the hash.
     * @since 1.0.0
     */
    override fun hashCode(): Int = listOf(id, key).hashCode()

    /**
     * Shows the id, never the key.
     *
     * @return the key as text.
     * @since 1.0.0
     */
    override fun toString(): String = "RingKey($id)"
}
