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
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.registry.coordinated
import com.davils.kortex.controlplane.internal.rollout.isProgressing
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import com.davils.kvant.concurrency.Session
import com.davils.kvant.concurrency.lock.mutex
import com.davils.kvant.concurrency.session
import com.davils.kvant.core.EtcdClient
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

private const val BEATS: Int = 3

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
    private val hooks: ControllerHooks = ControllerHooks(),
) {
    private val beat: Duration = leadership / BEATS
    private var lastReady: Int = 0
    private var panicUntil: Instant = Instant.DISTANT_PAST
    private var isPanicReported: Boolean = false
    private val servicesOf: ConcurrentHashMap<String, String> = ConcurrentHashMap()

    suspend fun run() {
        while (true) {
            campaign()
            delay(beat)
        }
    }

    suspend fun reconcile(fence: Fence, dirty: Set<String>? = null) {
        val listed = cachedInstances() ?: instances.list().getOrNull()?.items ?: return
        val current = cachedSlices() ?: slices.list().getOrNull()?.items ?: return
        if (dirty == null) listed.forEach(::servedBy)
        reconcile(listed = listed, current = current, fence = fence, dirty = dirty)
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
        dirty: Set<String>? = null,
    ) {
        val now = clock.now()
        val ready = listed.count { instance -> instance.status.ready }
        val isPanickingBefore = now < panicUntil || isPanicReported
        if (Dampening.isPanic(previousReady = lastReady, ready = ready, policy = policy)) {
            panicUntil = now + policy.panicHold
            if (!isPanickingBefore) hooks.report(ControlPlaneEvent.PanicEntered(ready = ready, previous = lastReady))
        }
        lastReady = ready
        val isPanicking = now < panicUntil
        if (isPanickingBefore && !isPanicking) hooks.report(ControlPlaneEvent.PanicExited)
        isPanicReported = isPanicking
        val planning = Planning(origin = origin, policy = policy, now = now, isPanicking = isPanicking)
        val own = current.filter { slice -> slice.origin.cell == origin.cell }
        val membersByService = listed.groupBy { instance -> instance.spec.service }
        val slicesByService = own.groupBy { slice -> slice.service }
        val services = membersByService.keys + slicesByService.keys
        val due = dirty?.let { marked -> services.filter { service -> service in marked } } ?: services
        due.forEach { service ->
            val planned = planning.planOf(
                service = service,
                members = membersByService[service].orEmpty(),
                existing = slicesByService[service].orEmpty(),
                split = splitOf(service),
            )
            planned.written.forEach { slice -> slices.put(resource = slice, fence = fence) }
            planned.dropped.forEach { slice -> drop(slice, fence) }
        }
    }

    private fun marked(change: Change<ControlPlaneInstance>, dirty: DirtyServices) {
        when (change) {
            is Change.Put -> dirty.mark(servedBy(change.resource))
            is Change.Deleted -> dirty.mark(servicesOf.remove(change.name))
            is Change.Bookmark -> Unit
            is Change.Cancelled -> dirty.mark(null)
        }
    }

    private fun servedBy(instance: ControlPlaneInstance): String {
        val service = instance.spec.service
        servicesOf[instance.metadata.name] = service
        return service
    }

    private fun splitOf(service: String): ControlPlaneSplit? {
        val rollouts = caches.rollouts?.run { snapshot.items.values }.orEmpty()
        val rollout = rollouts.firstOrNull { found -> found.service == service } ?: return null
        val status = rollout.status ?: startOf(rollout)
        val zones = rollout.steps
            .getOrNull(status.step)
            ?.zones
            ?.takeIf { isProgressing(rollout) }
        return ControlPlaneSplit(
            canary = rollout.canary,
            weight = status.weight,
            zones = zones,
            splitBy = rollout.splitBy,
            seed = rollout.metadata.name,
        )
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
            val dirty = DirtyServices()
            val watching = launch { instances.watch(null).collect { change -> marked(change, dirty) } }
            held.taken()
            val leading = launch {
                var due: Set<String>? = null
                while (true) {
                    reconcile(fence, due)
                    due = dirty.next(beat)
                }
            }
            val judging = launch {
                while (true) {
                    hooks.judge(fence)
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

    private companion object {
        private const val LEADER: String = "/kortex/control-plane/leader"
    }
}
