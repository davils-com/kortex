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

package com.davils.kortex.agent.internal

import com.davils.kore.core.failure.attempted
import com.davils.kortex.controlplane.api.client.ControlPlaneInstancesClient
import com.davils.kortex.controlplane.api.model.ControlPlaneInstance
import com.davils.kortex.controlplane.api.operation.ControlPlaneGetInstanceResult
import com.davils.kortex.controlplane.api.operation.ControlPlaneHeartbeatInstanceResult
import com.davils.kortex.controlplane.api.operation.ControlPlanePutInstanceResult
import kotlinx.coroutines.delay
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

internal class Registration(
    private val client: ControlPlaneInstancesClient,
    private val name: String,
    private val describe: (Boolean) -> ControlPlaneInstance,
    private val readiness: suspend () -> Boolean,
    private val interval: Duration,
) {
    private val version: AtomicReference<Long?> = AtomicReference(null)
    private val reported: AtomicReference<Boolean?> = AtomicReference(null)

    val isRegistered: Boolean get() = version.load() != null

    val isReported: Boolean? get() = reported.load()

    suspend fun run(): Nothing {
        while (true) {
            attempted { step() }
            delay(interval)
        }
    }

    suspend fun step() {
        val isReady = attempted { readiness() }.getOrNull() == true
        val known = version.load()
        if (known != null && reported.load() == isReady) return beat()
        put(isReady = isReady, known = known)
    }

    suspend fun deregister() {
        version.store(null)
        reported.store(null)
        client.deleteInstance(name)
    }

    private suspend fun put(isReady: Boolean, known: Long?) {
        val desired = describe(isReady)
        val body = desired.copy(metadata = desired.metadata.copy(resourceVersion = known))
        val result = client.putInstance(name, body)
        val written = (result as? ControlPlanePutInstanceResult.Ok)?.body
        written?.let { found -> record(version = found.metadata.resourceVersion, isReady = isReady) }
        if (result is ControlPlanePutInstanceResult.Conflict) refresh()
    }

    private suspend fun refresh() {
        val found = client.getInstance(name) as? ControlPlaneGetInstanceResult.Ok
        val body = found?.body
        val metadata = body?.metadata
        record(version = metadata?.resourceVersion, isReady = null)
    }

    private suspend fun beat() {
        val result = client.heartbeatInstance(name)
        if (result is ControlPlaneHeartbeatInstanceResult.NotFound) record(version = null, isReady = null)
    }

    private fun record(version: Long?, isReady: Boolean?) {
        this.version.store(version)
        reported.store(isReady)
    }
}
