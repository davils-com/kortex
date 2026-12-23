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
 * Describes where a standard endpoint of a service is served: on which kinds of listener.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class EndpointBuilder internal constructor(defaults: Set<Exposure>) :
    ValidatingBuilder<EndpointConfiguration>() {
    override val subject: String get() = "endpoint"

    /**
     * The kinds of listener the endpoint is served on; never empty.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var exposures: Set<Exposure> = defaults
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): EndpointConfiguration = EndpointConfiguration(exposures.toSet())
}
