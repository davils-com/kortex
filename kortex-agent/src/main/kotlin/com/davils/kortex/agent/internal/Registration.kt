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

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.random.Entropy
import com.davils.kore.core.random.SecureEntropy
import com.davils.kore.core.random.nextFraction
import com.davils.kortex.agent.AgentEvent
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneHeartbeatInstanceResult
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutInstanceResult
import kotlinx.coroutines.delay
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.ComparableTimeMark
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class Registration(
    private val client: ControlPlaneInstancesClient,
    private val name: String,
    private val describe: (Boolean) -> ControlPlaneInstance,
    private val readiness: suspend () -> Boolean,
    private val interval: Duration,
    private val entropy: Entropy = SecureEntropy,
    private val timeSource: TimeSource.WithComparableMarks = TimeSource.Monotonic,
    private val report: (AgentEvent) -> Unit = {},
    private val signals: () -> ControlPlaneSignals? = { null },
    private val orders: Orders = Orders(),
) {
    private val version: AtomicReference<Long?> = AtomicReference(null)
    private val reported: AtomicReference<Boolean?> = AtomicReference(null)
    private val confirmed: AtomicReference<ComparableTimeMark?> = AtomicReference(null)
    private val lost: AtomicBoolean = AtomicBoolean(false)
    private val missed: AtomicBoolean = AtomicBoolean(false)
    private val leaving: AtomicBoolean = AtomicBoolean(false)

    val isConfirmed: Boolean get() = confirmed.load()?.let { mark -> mark.elapsedNow() < interval * LOST_AFTER } == true

    val isRegistered: Boolean get() = version.load() != null

    val isReported: Boolean? get() = reported.load()

    suspend fun run(): Nothing {
        while (true) {
            tried()
            noticed()
            delay(pause())
        }
    }

    suspend fun tried() {
        val before = confirmed.load()
        attempted { step() }
        missed.store(confirmed.load() == before)
    }

    fun pause(): Duration {
        val isHurried = missed.load() && isConfirmed
        val base = (interval / HURRY).takeIf { isHurried } ?: interval
        return base * (LEAST + SPREAD * entropy.nextFraction())
    }

    fun health(): Health = Health.Up.takeIf { isConfirmed } ?: Health.degraded(ReasonCode.Reported)

    fun noticed() {
        val isLost = confirmed.load() != null && !isConfirmed
        if (isLost && lost.compareAndSet(expectedValue = false, newValue = true)) {
            report(AgentEvent.RegistrationLost(name))
        }
        if (!isLost && lost.compareAndSet(expectedValue = true, newValue = false)) {
            report(AgentEvent.RegistrationRestored(name))
        }
    }

    suspend fun step() {
        val isReady = attempted { readiness() }.getOrNull() == true
        val known = version.load()
        if (known != null && reported.load() == isReady) return beat()
        put(isReady = isReady, known = known)
    }

    suspend fun deregister() {
        val known = version.load()
        version.store(null)
        reported.store(null)
        val first = terminated(known)
        val result = first.takeUnless { found -> found is ControlPlanePutInstanceResult.Conflict }
            ?: current()?.run { terminated(resourceVersion) }
        val isKept = result != null && result !is ControlPlanePutInstanceResult.Ok
        if (isKept) client.deleteInstance(name)
    }

    private suspend fun terminated(known: Long?): ControlPlanePutInstanceResult {
        val described = describe(false)
        val metadata = described.metadata.copy(resourceVersion = known)
        val terminating = described.copy(metadata = metadata, status = described.status.copy(terminating = true))
        return client.putInstance(name, terminating)
    }

    private suspend fun current(): ControlPlaneMetadata? {
        val found = client.getInstance(name) as? ControlPlaneGetInstanceResult.Ok
        return found?.run { body.metadata }
    }

    private suspend fun put(isReady: Boolean, known: Long?) {
        val desired = describe(isReady)
        val body = desired.copy(metadata = desired.metadata.copy(resourceVersion = known))
        val result = client.putInstance(name, body)
        val written = (result as? ControlPlanePutInstanceResult.Ok)?.body
        written?.let { found ->
            record(version = found.metadata.resourceVersion, isReady = isReady)
            confirmed.store(timeSource.markNow())
            orders.placed(found.status.locality)
            if (found.status.draining == true) ordered()
        }
        if (result is ControlPlanePutInstanceResult.Conflict) refresh()
    }

    private suspend fun refresh() {
        val metadata = current()
        record(version = metadata?.resourceVersion, isReady = null)
    }

    private suspend fun beat() {
        val result = client.heartbeatInstance(name, signals())
        val answer = (result as? ControlPlaneHeartbeatInstanceResult.Ok)?.body
        if (answer != null) confirmed.store(timeSource.markNow())
        if (answer?.draining == true) ordered()
        if (result is ControlPlaneHeartbeatInstanceResult.NotFound) record(version = null, isReady = null)
    }

    private fun ordered() {
        if (!leaving.compareAndSet(expectedValue = false, newValue = true)) return
        report(AgentEvent.DrainOrdered(name))
        orders.drained()
    }

    private fun record(version: Long?, isReady: Boolean?) {
        this.version.store(version)
        reported.store(isReady)
    }

    private companion object {
        private const val LOST_AFTER: Int = 3
        private const val HURRY: Int = 6
        private const val LEAST: Double = 0.8
        private const val SPREAD: Double = 0.4
    }
}
