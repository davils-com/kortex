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

package com.davils.kortex.core.flags

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes where the flags of a service are evaluated by default.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class FlagsBuilder internal constructor() : ValidatingBuilder<FlagsConfiguration>() {
    override val subject: String get() = "flags"

    /**
     * The cell of the instance, a label of up to 63 characters, or `null`; `null` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var cell: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The region of the instance, a label of up to 63 characters, or `null`; `null` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var region: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The zone of the instance, a label of up to 63 characters, or `null`; `null` by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var zone: String? = null
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): FlagsConfiguration = FlagsConfiguration(cell = cell, region = region, zone = zone)
}
