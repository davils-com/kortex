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

package com.davils.kortex.core.process

import com.davils.knot.shutdown.process.ShutdownRuntime
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.core.process.internal.InstalledProvider

/**
 * The validated configuration of the addon [Process].
 *
 * Immutable and thread-safe.
 *
 * @since 1.0.0
 */
public class ProcessConfiguration internal constructor(providers: List<ProcessProvider>) : Validatable {
    private val count: Int = providers.size

    internal val provider: ProcessProvider =
        providers.firstOrNull() ?: InstalledProvider(runtime = ShutdownRuntime.Platform) {}

    override fun ValidationScope.validate() {
        if (count > 1) fail("is tuned more than once", ViolationCode.DUPLICATE)
    }

    /**
     * Shows whether the defaults of the platform are tuned.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String = "ProcessConfiguration(isTuned=${count > 0})"
}
