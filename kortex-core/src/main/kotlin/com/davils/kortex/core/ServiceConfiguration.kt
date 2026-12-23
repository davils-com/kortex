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

package com.davils.kortex.core

import com.davils.knot.shutdown.log.FailureLogging
import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope

/**
 * The validated description of a service, as [ServiceBuilder] assembles it.
 *
 * Immutable and thread-safe.
 *
 * @property failureDetail how much of a failure the shutdown and the failure handler show in the log.
 * @since 1.0.0
 */
public class ServiceConfiguration internal constructor(public val failureDetail: FailureLogging) : Validatable {
    override fun ValidationScope.validate(): Unit = Unit

    /**
     * Shows how much of a failure the log shows.
     *
     * @return the configuration as text.
     * @since 1.0.0
     */
    override fun toString(): String = "ServiceConfiguration(failureDetail=$failureDetail)"
}
