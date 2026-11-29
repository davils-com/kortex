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

package com.davils.kortex.core.health

import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.Impact
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * A health indicator a plugin contributes under [HealthIndicators], such as the database of a plugin of Postgres.
 *
 * Immutable and thread-safe.
 *
 * @property name the name of the indicator, unique within its probe: a lower-case letter, then lower-case letters,
 *   digits and `_`, at most 63 characters, such as `postgres` or `orders_queue`.
 * @property indicator the indicator; it is asked on every evaluation of its probe and must not block.
 * @property probe the probe it counts towards; [Probe.Readiness] by default.
 * @property impact how far it pulls its probe down: [Impact.Critical] fails it, [Impact.Degrading] only warns.
 * @property timeout how long one check may take before it counts as down.
 * @throws IllegalArgumentException when [name] is not such a name or [timeout] is not positive.
 * @since 1.0.0
 */
public class IndicatorContribution(
    public val name: String,
    public val indicator: HealthIndicator,
    public val probe: Probe = Probe.Readiness,
    public val impact: Impact = Impact.Critical,
    public val timeout: Duration = DEFAULT_TIMEOUT_SECONDS.seconds,
) {
    init {
        require(names.matches(name)) { "A health indicator needs a name like orders_queue" }
        require(timeout.isPositive()) { "The timeout of a health indicator must be positive" }
    }

    override fun toString(): String = "IndicatorContribution($name, $probe, $impact)"

    private companion object {
        private const val DEFAULT_TIMEOUT_SECONDS: Int = 5
        private val names: Regex = Regex("[a-z][a-z0-9_]{0,62}")
    }
}
