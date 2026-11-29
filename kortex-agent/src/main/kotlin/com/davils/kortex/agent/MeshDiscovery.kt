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

import com.davils.kortex.client.Discovery
import com.davils.kortex.client.Endpoint
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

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
    private val known: AtomicReference<Map<String, List<Endpoint>>> = AtomicReference(emptyMap())

    /**
     * The services that have ready instances now.
     *
     * @since 1.0.0
     */
    public val services: Set<String> get() = known.load().keys

    override suspend fun endpoints(service: String): List<Endpoint> = known.load()[service].orEmpty()

    internal fun replace(endpoints: Map<String, List<Endpoint>>) {
        known.store(endpoints.filterValues { found -> found.isNotEmpty() })
    }

    override fun toString(): String = "MeshDiscovery($services)"
}
