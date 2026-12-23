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

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.HealthRegistry
import com.davils.kollect.core.health.HealthReport
import com.davils.kollect.core.health.ReasonCode
import com.davils.kollect.core.health.healthRegistry
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.health.Probe
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import com.davils.kollect.core.health.Health as IndicatorHealth

/**
 * The probes of the health of a running service, the instance of the addon [Health]: liveness, readiness and
 * startup, each evaluated through kollect from the indicators the addons of the service contributed.
 *
 * Readiness fails until every addon started and from the moment the shutdown of the service begins, so that no new
 * traffic reaches a service that drains. Thread-safe; an evaluation never throws, a failing or slow indicator counts
 * as down.
 *
 * @since 1.0.0
 */
@OptIn(ExperimentalAtomicApi::class)
public class HealthReports internal constructor(context: AddonContext, contributions: List<IndicatorContribution>) {
    private val startMark: AtomicBoolean = AtomicBoolean(false)
    private val started: HealthIndicator = HealthIndicator {
        IndicatorHealth.Up.takeIf { startMark.load() } ?: NOT_STARTED
    }
    private val liveness: HealthRegistry = registryOf(context, contributions, Probe.Liveness, ALIVE to alive)
    private val readiness: HealthRegistry = registryOf(
        context = context,
        contributions = contributions,
        probe = Probe.Readiness,
        STARTED to started,
        SHUTDOWN to context.shutdown,
    )
    private val startup: HealthRegistry = registryOf(context, contributions, Probe.Startup, STARTED to started)

    /**
     * Evaluates whether the service lives.
     *
     * @return the report.
     * @since 1.0.0
     */
    public suspend fun liveness(): HealthReport = liveness.evaluate()

    /**
     * Evaluates whether the service is ready for traffic.
     *
     * @return the report.
     * @since 1.0.0
     */
    public suspend fun readiness(): HealthReport = readiness.evaluate()

    /**
     * Evaluates whether the service has started.
     *
     * @return the report.
     * @since 1.0.0
     */
    public suspend fun startup(): HealthReport = startup.evaluate()

    internal fun markStarted() {
        startMark.store(true)
    }

    override fun toString(): String = "HealthReports(started=${startMark.load()})"

    private companion object {
        private const val ALIVE: String = "service"
        private const val STARTED: String = "started"
        private const val SHUTDOWN: String = "shutdown"
        private val NOT_STARTED: IndicatorHealth = IndicatorHealth.down(ReasonCode.Reported)
        private val alive: HealthIndicator = HealthIndicator { IndicatorHealth.Up }

        private fun registryOf(
            context: AddonContext,
            contributions: List<IndicatorContribution>,
            probe: Probe,
            vararg own: Pair<String, HealthIndicator>,
        ): HealthRegistry = healthRegistry(meters = context.meters, clock = context.clock) {
            own.forEach { (name, indicator) -> indicator(name = name, indicator = indicator) }
            contributions.filter { contribution -> contribution.probe == probe }.forEach { contribution ->
                indicator(
                    name = contribution.name,
                    impact = contribution.impact,
                    timeout = contribution.timeout,
                    indicator = contribution.indicator,
                )
            }
        }
    }
}
