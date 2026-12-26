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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.agent

import com.davils.kortex.agent.internal.Destinations
import com.davils.kortex.agent.internal.Located
import com.davils.kortex.agent.internal.isLeftBy
import com.davils.kortex.agent.internal.movedTo
import com.davils.kortex.agent.internal.seen
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLocality
import com.davils.kortex.network.client.Discovery
import com.davils.kortex.network.client.Endpoint
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.concurrent.atomics.update

/**
 * The endpoints of the ready instances of the services of the mesh, as the [Agent] sees them in the endpoint slices of
 * the control plane; hand it to the clients as their discovery. An instance on the same host is found over IPC when
 * the agent names its host, and on the mesh otherwise.
 *
 * It knows no endpoint until the agent has listed the slices once; the clients then fall back on the static endpoints
 * of their targets, such as those of the control plane itself.
 *
 * @since 1.0.0
 */
public class MeshDiscovery : Discovery {
    private val known: AtomicReference<Map<String, Destinations>> = AtomicReference(emptyMap())
    private val draws: AtomicLong = AtomicLong(0L)
    private val located: AtomicReference<Located> = AtomicReference(Located(zone = null))

    /**
     * The zone of the agent that fills this discovery, so that calls prefer the instances of that zone; `null` until
     * the agent starts or when it names no zone.
     *
     * @since 1.0.0
     */
    override val zone: String? get() = located.load().zone

    /**
     * The cell of the agent that fills this discovery, as the control plane stamped it on its instance, so that
     * calls prefer the instances of that cell; `null` until the instance is registered.
     *
     * @since 1.0.0
     */
    override val cell: String? get() = located.load().cell

    /**
     * The region of the agent that fills this discovery, as the control plane stamped it on its instance, so that
     * calls stay in it; `null` until the instance is registered.
     *
     * @since 1.0.0
     */
    override val region: String? get() = located.load().region

    /**
     * The services that have ready instances now.
     *
     * @since 1.0.0
     */
    public val services: Set<String> get() = known.load().keys

    override suspend fun endpoints(service: String): List<Endpoint> {
        val found = known.load()[service] ?: return emptyList()
        val draw = draws.fetchAndIncrement() * GOLDEN_RATIO
        return located.load().seen(found.chosen(draw % 1.0))
    }

    internal fun locate(zone: String?) {
        located.store(Located(zone = zone))
    }

    internal fun place(locality: ControlPlaneLocality?) {
        val found = locality ?: return
        located.update { current ->
            current.movedTo(Located(zone = found.zone ?: current.zone, cell = found.cell, region = found.region))
        }
    }

    internal fun replace(endpoints: Map<String, Destinations>) {
        val reachable = endpoints.filterValues { found -> found.all.isNotEmpty() }
        known.store(reachable)
        val all = reachable.values.flatMap { found -> found.all }
        located.update { current -> current.takeUnless { place -> place.isLeftBy(all) } ?: current.copy(former = null) }
    }

    override fun toString(): String = "MeshDiscovery($services)"

    private companion object {
        private const val GOLDEN_RATIO: Double = 0.618_033_988_749_895
    }
}
