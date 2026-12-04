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

package com.davils.kortex.controlplane.internal.controller

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.api.model.ControlPlaneEndpointSlice
import com.davils.kortex.controlplane.api.model.ControlPlaneInstance
import com.davils.kortex.controlplane.api.model.ControlPlaneMetadata
import com.davils.kortex.controlplane.api.model.ControlPlaneOrigin
import com.davils.kortex.controlplane.api.model.ControlPlaneSliceEndpoint
import com.davils.kortex.controlplane.api.model.ControlPlaneSplit
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.registry.coordinated
import com.davils.kortex.controlplane.internal.rollout.isProgressing
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kvant.concurrency.Session
import com.davils.kvant.concurrency.lock.mutex
import com.davils.kvant.concurrency.session
import com.davils.kvant.core.EtcdClient
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

private const val BEATS: Int = 3
private const val NO_INDEX: Int = -1

internal class EndpointController(
    private val client: EtcdClient,
    private val instances: Resources<ControlPlaneInstance>,
    private val slices: Resources<ControlPlaneEndpointSlice>,
    private val leadership: Duration,
    private val origin: ControlPlaneOrigin,
    private val clock: Clock,
    private val policy: DampeningPolicy = DampeningPolicy(),
    private val held: Leadership = Leadership(),
    private val caches: ControllerCaches = ControllerCaches(),
    private val judge: suspend (Fence) -> Unit = {},
) {
    private val beat: Duration = leadership / BEATS
    private var lastReady: Int = 0
    private var panicUntil: Instant = Instant.DISTANT_PAST

    suspend fun run() {
        while (true) {
            campaign()
            delay(beat)
        }
    }

    suspend fun reconcile(fence: Fence) {
        val listed = cachedInstances() ?: instances.list().getOrNull()?.items ?: return
        val current = cachedSlices() ?: slices.list().getOrNull()?.items ?: return
        reconcile(listed = listed, current = current, fence = fence)
    }

    private fun cachedInstances(): List<ControlPlaneInstance>? {
        val snapshot = caches.instances?.run { snapshot.takeIf { found -> found.isSynced } }
        return snapshot?.run { items.values.toList() }
    }

    private suspend fun cachedSlices(): List<ControlPlaneEndpointSlice>? {
        val cache = caches.slices ?: return null
        val revision = slices.revision().getOrNull()
        return revision?.let { seen -> cache.reached(seen) }?.run { items.values.toList() }
    }

    private suspend fun reconcile(
        listed: List<ControlPlaneInstance>,
        current: List<ControlPlaneEndpointSlice>,
        fence: Fence,
    ) {
        val now = clock.now()
        val ready = listed.count { instance -> instance.status.ready }
        if (Dampening.isPanic(previousReady = lastReady, ready = ready, policy = policy)) {
            panicUntil = now + policy.panicHold
        }
        lastReady = ready
        val isPanicking = now < panicUntil
        val own = current.filter { slice -> slice.origin.cell == origin.cell }
        val membersByService = listed.groupBy { instance -> instance.spec.service }
        val slicesByService = own.groupBy { slice -> slice.service }
        val services = membersByService.keys + slicesByService.keys
        services.forEach { service ->
            val members = membersByService[service].orEmpty()
            val existing = slicesByService[service].orEmpty()
            val next = Dampening.next(
                previous = existing.flatMap { slice -> slice.endpoints },
                instances = members,
                now = now,
                policy = policy,
                isPanicking = isPanicking,
            )
            rewrite(service = service, existing = existing, next = next, fence = fence)
        }
    }

    private suspend fun rewrite(
        service: String,
        existing: List<ControlPlaneEndpointSlice>,
        next: List<ControlPlaneSliceEndpoint>,
        fence: Fence,
    ) {
        val indexed = existing.associateBy { slice -> Slicing.indexOf(slice.metadata.name) ?: NO_INDEX }
        val size = (indexed.keys.maxOrNull() ?: NO_INDEX) + 1
        val previous = List(size) { index -> indexed[index]?.endpoints.orEmpty().map { endpoint -> endpoint.instance } }
        val packed = Slicing.pack(previous = previous, desired = next)
        val split = splitOf(service)
        packed.slices.forEachIndexed { index, endpoints ->
            val slice = sliceOf(service = service, index = index, endpoints = endpoints, existing = indexed[index])
            write(desired = slice.copy(split = split), existing = indexed[index], fence = fence)
        }
        val beyond = indexed.filterKeys { index -> index >= packed.slices.size || index == NO_INDEX }
        beyond.values.forEach { slice -> drop(slice, fence) }
    }

    private suspend fun write(desired: ControlPlaneEndpointSlice, existing: ControlPlaneEndpointSlice?, fence: Fence) {
        val isEmpty = desired.endpoints.isEmpty()
        existing?.takeIf { isEmpty }?.let { slice -> drop(slice, fence) }
        val isChanged = existing == null || existing.endpoints != desired.endpoints || existing.split != desired.split
        if (!isEmpty && isChanged) slices.put(resource = desired, fence = fence)
    }

    private fun splitOf(service: String): ControlPlaneSplit? {
        val rollouts = caches.rollouts?.run { snapshot.items.values }.orEmpty()
        val rollout = rollouts.firstOrNull { found -> found.service == service } ?: return null
        val status = rollout.status ?: startOf(rollout)
        val zones = rollout.steps
            .getOrNull(status.step)
            ?.zones
            ?.takeIf { isProgressing(rollout) }
        return ControlPlaneSplit(canary = rollout.canary, weight = status.weight, zones = zones)
    }

    private suspend fun drop(slice: ControlPlaneEndpointSlice, fence: Fence) {
        slices.delete(name = slice.metadata.name, version = slice.metadata.resourceVersion, fence = fence)
    }

    private suspend fun campaign() {
        coordinated {
            coroutineScope {
                val session = client.session(this) { ttl = leadership }
                try {
                    val mutex = session.mutex(LEADER)
                    mutex.lock()
                    lead(session, Fence(key = mutex.key, revision = mutex.revision))
                } finally {
                    withContext(NonCancellable) { coordinated { session.close() } }
                }
            }
        }
    }

    private suspend fun lead(session: Session, fence: Fence) {
        coroutineScope {
            val changes = Channel<Unit>(Channel.CONFLATED)
            val watching = launch { instances.watch(null).collect { _ -> changes.trySend(Unit) } }
            held.taken()
            val leading = launch {
                while (true) {
                    reconcile(fence)
                    withTimeoutOrNull(beat) { changes.receive() }
                }
            }
            val judging = launch {
                while (true) {
                    judge(fence)
                    delay(beat)
                }
            }
            try {
                session.awaitDone()
            } finally {
                held.lost()
                leading.cancel()
                judging.cancel()
                watching.cancel()
            }
        }
    }

    private fun sliceOf(
        service: String,
        index: Int,
        endpoints: List<ControlPlaneSliceEndpoint>,
        existing: ControlPlaneEndpointSlice?,
    ): ControlPlaneEndpointSlice {
        val version = existing?.run { metadata.resourceVersion }
        val name = Slicing.nameOf(cell = origin.cell, service = service, index = index)
        val metadata = ControlPlaneMetadata(name = name, resourceVersion = version)
        return ControlPlaneEndpointSlice(metadata = metadata, service = service, origin = origin, endpoints = endpoints)
    }

    private companion object {
        private const val LEADER: String = "/kortex/control-plane/leader"
    }
}
