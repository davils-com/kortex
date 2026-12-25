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
package com.davils.kortex.core.extension

import com.davils.kaddon.core.addon.AddonId
import com.davils.kaddon.core.addon.AddonSetup
import com.davils.kaddon.core.addon.Dependency
import com.davils.kaddon.core.extension.Extensions
import com.davils.kaddon.core.health.HealthStatus
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.flags.FlagSource
import com.davils.kortex.core.health.IndicatorContribution
import com.davils.kortex.core.logging.EventLog
import com.davils.kortex.core.tuning.TuningSource

/**
 * What the addons of a service contribute to each other through the extension points every service declares:
 * [com.davils.kortex.core.health.HealthIndicators], [com.davils.kortex.core.logging.EventLogs],
 * [com.davils.kortex.core.tuning.TuningSources], [com.davils.kortex.core.flags.FlagSources] and
 * [com.davils.kortex.core.coordination.Coordinations]. An addon reaches it with [serviceExtensions].
 *
 * Every property reads the extensions of the moment it is asked, so an addon that is loaded or unloaded while the
 * service runs is seen by the next read.
 *
 * Thread-safe.
 *
 * @since 1.0.0
 */
public class ServiceExtensions internal constructor(
    private val indicators: Extensions<IndicatorContribution>,
    private val logs: Extensions<EventLog<*>>,
    private val tunings: Extensions<TuningSource>,
    private val flags: Extensions<FlagSource>,
    private val coordinations: Extensions<Coordination>,
    private val health: suspend () -> HealthStatus,
    private val stopping: () -> Boolean,
) {
    internal val isStopping: Boolean get() = stopping()

    /**
     * The health indicators of the addons.
     *
     * @since 1.0.0
     */
    public val healthIndicators: List<IndicatorContribution> get() = indicators.contributed()

    /**
     * How the addons want their events logged.
     *
     * @since 1.0.0
     */
    public val eventLogs: List<EventLog<*>> get() = logs.contributed()

    /**
     * The sources that change the configuration of the service while it runs.
     *
     * @since 1.0.0
     */
    public val tuningSources: List<TuningSource> get() = tunings.contributed()

    /**
     * The sources of the feature flags.
     *
     * @since 1.0.0
     */
    public val flagSources: List<FlagSource> get() = flags.contributed()

    /**
     * The coordination of the instances of the service, or `null` when the service runs alone. It serves once the
     * addon that brings it started, so an addon uses it from its `started` block or later.
     *
     * @since 1.0.0
     */
    public val coordination: Coordination? get() = coordinations.contributed().firstOrNull()

    /**
     * Asks the host of the service for the health of its addons, the checks they declared with `health { }` included.
     *
     * @return the worst status of every addon.
     * @since 1.0.0
     */
    public suspend fun hostHealth(): HealthStatus = health()

    /**
     * Shows how many extensions the service holds.
     *
     * @return the extensions as text.
     * @since 1.0.0
     */
    override fun toString(): String =
        "ServiceExtensions(healthIndicators=${healthIndicators.size}, eventLogs=${eventLogs.size}, " +
            "tuningSources=${tuningSources.size}, flagSources=${flagSources.size}, " +
            "isCoordinated=${coordination != null})"

    internal companion object {
        const val ID: String = "com.davils.kortex.service"
    }
}

/**
 * Declares that this addon reads what the other addons of its service contribute. The host refuses the addon when no
 * service described it with `kortex { }`.
 *
 * @return the extensions of the service, available from `start` on.
 * @since 1.0.0
 */
public fun AddonSetup<*, *>.serviceExtensions(): Dependency<ServiceExtensions> =
    requires(AddonId(ServiceExtensions.ID), ServiceExtensions::class)

private fun <T : Any> Extensions<T>.contributed(): List<T> = values.value.map { extension -> extension.value }
