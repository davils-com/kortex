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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.ViolationCodes

/**
 * Where a standard endpoint is served, as [EndpointBuilder] describes it.
 *
 * Immutable and thread-safe.
 *
 * @property exposures the kinds of listener it is served on.
 * @since 1.0.0
 */
public class EndpointConfiguration internal constructor(public val exposures: Set<Exposure>) : Validatable {
    override fun ValidationScope.validate() {
        if (exposures.isNotEmpty()) return
        fail(::exposures, "must name at least one kind of listener", ViolationCodes.NO_EXPOSURE)
    }

    override fun toString(): String = "EndpointConfiguration($exposures)"
}
