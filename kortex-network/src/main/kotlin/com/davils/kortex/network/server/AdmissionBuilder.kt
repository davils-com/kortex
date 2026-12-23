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

package com.davils.kortex.network.server

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder

/**
 * Configures the [Admission] of a listener; every property starts at the default of its kind of listener.
 *
 * ```kotlin
 * mesh {
 *     admission {
 *         maxLimit = 4_096
 *     }
 * }
 * ```
 *
 * Not thread-safe; used only while the service is assembled.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class AdmissionBuilder internal constructor(defaults: Admission) : ValidatingBuilder<Admission>() {
    override val subject: String get() = "admission"

    /**
     * What the listener does with a call it would refuse; [AdmissionMode.Enforce] by default.
     *
     * @since 1.0.0
     */
    public var mode: AdmissionMode = defaults.mode
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the limit is found; [AdmissionAlgorithm.Gradient2] by default.
     *
     * @since 1.0.0
     */
    public var algorithm: AdmissionAlgorithm = defaults.algorithm
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The limit when the listener starts: 64 on public and mesh listeners, 32 on IPC listeners.
     *
     * @since 1.0.0
     */
    public var initialLimit: Int = defaults.initialLimit
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The smallest limit: 16 on public and mesh listeners, 8 on IPC listeners.
     *
     * @since 1.0.0
     */
    public var minLimit: Int = defaults.minLimit
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The largest limit: 1024 on public and IPC listeners, 2048 on mesh listeners.
     *
     * @since 1.0.0
     */
    public var maxLimit: Int = defaults.maxLimit
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The calls of `critical-plus` routes, such as the health probes, served at once; [DEFAULT_PROBES] by default.
     *
     * @since 1.0.0
     */
    public var probes: Int = defaults.probes
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The streams served at once; [DEFAULT_STREAMS] by default.
     *
     * @since 1.0.0
     */
    public var streams: Int = defaults.streams
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): Admission = Admission(
        mode = mode,
        algorithm = algorithm,
        initialLimit = initialLimit,
        minLimit = minLimit,
        maxLimit = maxLimit,
        probes = probes,
        streams = streams,
    )

    /**
     * The defaults and bounds of an admission.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The largest limit of a listener.
         *
         * @since 1.0.0
         */
        public const val MAX_LIMIT: Int = 65_536

        /**
         * The calls of `critical-plus` routes a listener serves at once by default.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_PROBES: Int = 16

        /**
         * The most calls of `critical-plus` routes a listener may serve at once.
         *
         * @since 1.0.0
         */
        public const val MAX_PROBES: Int = 1_024

        /**
         * The streams a listener serves at once by default.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_STREAMS: Int = 1_024

        /**
         * The most streams a listener may serve at once.
         *
         * @since 1.0.0
         */
        public const val MAX_STREAMS: Int = 65_536
    }
}
