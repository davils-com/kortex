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

package com.davils.kortex.addon.postgres

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Describes how the database coordinates the instances of the service; every value has a default.
 *
 * Not thread-safe: a description is written in one place.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class CoordinationBuilder internal constructor() : ValidatingBuilder<CoordinationConfiguration>() {
    override val subject: String get() = "coordination"

    /**
     * The schema of the tables; [DEFAULT_SCHEMA] by default. Services may share it, each sees its own leases only.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var schema: String = DEFAULT_SCHEMA
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether the service also starts when standbys follow the primary asynchronously; `false` by default, because a
     * failover to such a standby can forget the last leases and claims, so that work runs twice.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isAsynchronousAllowed: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): CoordinationConfiguration =
        CoordinationConfiguration(schema = schema, isAsynchronousAllowed = isAsynchronousAllowed)

    /**
     * The defaults of the coordination.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The schema of the tables unless another one is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_SCHEMA: String = "kortex_coordination"
    }
}
