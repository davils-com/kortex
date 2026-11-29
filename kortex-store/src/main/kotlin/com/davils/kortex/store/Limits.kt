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

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

/**
 * The limits of the store. Every input is checked against them before any work that grows with it.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The most bytes of a key.
     *
     * @since 1.0.0
     */
    public const val MAX_KEY_BYTES: Int = 4_096

    /**
     * The most bytes of a value.
     *
     * @since 1.0.0
     */
    public const val MAX_VALUE_BYTES: Int = 1_048_576

    /**
     * The most comparisons, and the most operations of each branch, of a transaction.
     *
     * @since 1.0.0
     */
    public const val MAX_TXN_OPERATIONS: Int = 128

    /**
     * The most key-value pairs one range returns; a range that finds more says so with `isMore`.
     *
     * @since 1.0.0
     */
    public const val MAX_RANGE_LIMIT: Int = 10_000

    /**
     * The key-value pairs a range returns unless it names its own limit.
     *
     * @since 1.0.0
     */
    public const val DEFAULT_RANGE_LIMIT: Int = 1_000

    /**
     * The most bytes of keys and values one range returns; a range that would return more stops before and says so
     * with `isMore`.
     *
     * @since 1.0.0
     */
    public const val MAX_RANGE_BYTES: Long = 8_388_608L

    /**
     * The shortest time to live of a lease.
     *
     * @since 1.0.0
     */
    public val MIN_LEASE_TTL: Duration = 1.seconds

    /**
     * The longest time to live of a lease.
     *
     * @since 1.0.0
     */
    public val MAX_LEASE_TTL: Duration = 1.days
}
