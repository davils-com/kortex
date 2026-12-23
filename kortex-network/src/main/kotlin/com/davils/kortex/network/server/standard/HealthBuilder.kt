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

package com.davils.kortex.network.server.standard

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import com.davils.kortex.network.server.Exposure

/**
 * Describes the probes of the health of a service: where they are served and how much they tell.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class HealthBuilder internal constructor() : ValidatingBuilder<HealthConfiguration>() {
    override val subject: String get() = "health"

    /**
     * The kinds of listener the probes are served on; every kind by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var exposures: Set<Exposure> = Exposure.entries.toSet()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Whether a probe names every indicator with its status and its reasons, or only the status of the whole; false by
     * default, so that a probe on a public listener tells nothing about the dependencies of the service.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var isDetailed: Boolean = false
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): HealthConfiguration = HealthConfiguration(exposures.toSet(), isDetailed)
}
