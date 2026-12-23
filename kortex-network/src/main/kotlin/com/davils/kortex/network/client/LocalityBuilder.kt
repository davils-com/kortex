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

package com.davils.kortex.network.client

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Configures the [Locality] of the clients; every property starts at its default.
 *
 * ```kotlin
 * clients {
 *     locality {
 *         overprovisioning = 1.2
 *         isCrossRegion = true
 *     }
 * }
 * ```
 *
 * Not thread-safe; used only while the service is assembled.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class LocalityBuilder internal constructor() : ValidatingBuilder<Locality>() {
    override val subject: String get() = "locality"

    /**
     * Whether the clients route by locality; [LocalityMode.Prefer] by default.
     *
     * @since 1.0.0
     */
    public var mode: LocalityMode = LocalityMode.Prefer
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How much more than its healthy share a tier takes; [DEFAULT_OVERPROVISIONING] by default.
     *
     * @since 1.0.0
     */
    public var overprovisioning: Double = DEFAULT_OVERPROVISIONING
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The healthy share below which every allowed endpoint takes calls; [DEFAULT_PANIC_THRESHOLD] by default.
     *
     * @since 1.0.0
     */
    public var panicThreshold: Double = DEFAULT_PANIC_THRESHOLD
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The endpoints the own zone needs to be a tier of its own; [DEFAULT_ZONE_ENDPOINTS] by default.
     *
     * @since 1.0.0
     */
    public var minZoneEndpoints: Int = DEFAULT_ZONE_ENDPOINTS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether endpoints of other regions take calls; `false` by default.
     *
     * @since 1.0.0
     */
    public var isCrossRegion: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): Locality = Locality(
        mode = mode,
        overprovisioning = overprovisioning,
        panicThreshold = panicThreshold,
        minZoneEndpoints = minZoneEndpoints,
        isCrossRegion = isCrossRegion,
    )

    /**
     * The defaults and bounds of the locality of the clients.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * How much more than its healthy share a tier takes by default.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_OVERPROVISIONING: Double = 1.4

        /**
         * The most overprovisioning.
         *
         * @since 1.0.0
         */
        public const val MAX_OVERPROVISIONING: Double = 4.0

        /**
         * The healthy share below which every allowed endpoint takes calls by default.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PANIC_THRESHOLD: Double = 0.5

        /**
         * The endpoints the own zone needs by default to be a tier of its own.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_ZONE_ENDPOINTS: Int = 2

        /**
         * The most endpoints the own zone may be asked to have.
         *
         * @since 1.0.0
         */
        public const val MAX_ZONE_ENDPOINTS: Int = 64
    }
}
