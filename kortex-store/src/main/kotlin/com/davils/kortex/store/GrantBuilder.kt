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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes what a principal or a role may do in the store.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every call throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class GrantBuilder internal constructor(private val principal: String?, private val role: String?) :
    ValidatingBuilder<Grant>() {
    private val reads: MutableList<KeyRange> = mutableListOf()
    private val writes: MutableList<KeyRange> = mutableListOf()

    override val subject: String get() = "grant"

    /**
     * Whether the history may be compacted; false by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isCompactAllowed: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Lets the keys of [range] be read and watched.
     *
     * @param range the keys.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun read(range: KeyRange) {
        checkOpen()
        reads += range
    }

    /**
     * Lets the keys of [range] be written and deleted.
     *
     * @param range the keys.
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public fun write(range: KeyRange) {
        checkOpen()
        writes += range
    }

    override fun assemble(): Grant = Grant(
        principal = principal,
        role = role,
        reads = reads.toList(),
        writes = writes.toList(),
        isCompactAllowed = isCompactAllowed,
    )
}
