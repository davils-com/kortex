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

import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.registry.Resources
import com.davils.kortex.controlplane.internal.registry.codeOf
import com.davils.kortex.controlplane.internal.registry.coordinated
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kvant.concurrency.Session
import com.davils.kvant.concurrency.lock.mutex
import com.davils.kvant.concurrency.session
import com.davils.kvant.core.EtcdClient
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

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
    private val panic: Panic = Panic(policy = policy, timeSource = hooks.timeSource, report = hooks.report)
    private val strangers: Strangers = Strangers()
    private val servicesOf: ConcurrentHashMap<String, String> = ConcurrentHashMap()

    suspend fun run() {
        while (true) {
            val failure = attempted { campaign() }.exceptionOrNull()
            failure?.let(::refused)
            delay(beat)
        }
    }

    private fun refused(failure: Throwable) {
        val code = codeOf(failure)
        if (held.refused(code)) hooks.report(ControlPlaneEvent.LeadershipFailed(code))
    }

    suspend fun reconcile(fence: Fence, dirty: Set<String>? = null): Boolean {
        val listed = cachedInstances() ?: instances.list().getOrNull()?.items
        val current = cachedSlices() ?: slices.list().getOrNull()?.items
        if (listed == null || current == null) return false
        if (dirty == null) listed.forEach(::servedBy)
        return reconcile(listed = listed, current = current, fence = fence, dirty = dirty)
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
    ): Boolean {
        val now = clock.now()
        val own = current.filter { slice -> slice.origin.cell == origin.cell }
        val longestTtl = listed.maxOfOrNull { instance -> instance.ttlSeconds ?: 0 } ?: 0
        val isPanicking = panic.isHolding(
            ready = listed.count { instance -> instance.status.ready },
            known = own.sumOf { slice -> slice.endpoints.size },
            longestTtl = longestTtl.seconds,
        )
        val planning = Planning(
            origin = origin,
            policy = policy,
            now = now,
            isPanicking = isPanicking,
            packing = hooks.packing,
        )
        val membersByService = listed.groupBy { instance -> instance.spec.service }
        val slicesByService = own.groupBy { slice -> slice.service }
        val services = membersByService.keys + slicesByService.keys
        val due = dirty?.let { marked -> services.filter { service -> service in marked } } ?: services
        val splitting = Splitting(caches.rollouts)
        val failures = mutableListOf<ControlPlaneFailure>()
        due.forEach { service ->
            hooks.faults.contained(work = ENDPOINTS, subject = service) {
                val existing = slicesByService[service].orEmpty()
                val members = membersByService[service].orEmpty()
                val planned = planning.planOf(
                    service = service,
                    members = members,
                    existing = existing,
                    split = splitting.splitOf(service = service, members = members, existing = existing),
                )
                hooks.overflow.noted(service = service, count = planned.overflow)
                val refused = applied(planned, fence)
                failures += refused
                check(ControlPlaneFailure.Invalid !in refused) { "The registry refuses a slice" }
            }
        }
        if (!isPanicking) {
            val taking = listed.filter(Dampening::isTaking)
            val names = taking.map { instance -> instance.metadata.name }.toSet()
            val planned = strangers.planOf(slices = strangersIn(current), taking = names, now = now)
            failures += applied(planned, fence)
        }
        return failures.isEmpty()
    }

    private suspend fun applied(planned: Planned, fence: Fence): List<ControlPlaneFailure> {
        val written = planned.written.mapNotNull { slice ->
            val put = slices.put(resource = slice, fence = fence)
            put.failureOrNull()
        }
        val dropped = planned.dropped.mapNotNull { slice ->
            val version = slice.metadata.resourceVersion
            val deleted = slices.delete(name = slice.metadata.name, version = version, fence = fence)
            deleted.failureOrNull()
        }
        return written + dropped.filter { failure -> failure != ControlPlaneFailure.Missing }
    }

    private fun strangersIn(current: List<ControlPlaneEndpointSlice>): List<ControlPlaneEndpointSlice> {
        val snapshot = caches.peerings?.run { snapshot.takeIf { found -> found.isSynced } } ?: return emptyList()
        val peerings = snapshot.items.values
        val peered = peerings.map { peering -> peering.cell }
        return current.filter { slice -> slice.origin.cell != origin.cell && slice.origin.cell !in peered }
    }

    private fun marked(change: Change<ControlPlaneInstance>, dirty: DirtyServices) {
        when (change) {
            is Change.Put -> dirty.mark(servedBy(change.resource))
            is Change.Deleted -> dirty.mark(servicesOf.remove(change.name))
            is Change.Bookmark -> Unit
            is Change.Cancelled -> dirty.mark(null)
        }
    }

    private fun markedByRollout(change: Change<ControlPlaneRollout>, dirty: DirtyServices) {
        when (change) {
            is Change.Put -> dirty.mark(change.resource.service)
            is Change.Deleted, is Change.Cancelled -> dirty.mark(null)
            is Change.Bookmark -> Unit
        }
    }

    private fun servedBy(instance: ControlPlaneInstance): String {
        val service = instance.spec.service
        servicesOf[instance.metadata.name] = service
        return service
    }

    private suspend fun campaign() {
        coroutineScope {
            val session = client.session(this) { ttl = leadership }
            try {
                val mutex = session.mutex(LEADER)
                val isFree = mutex.tryLock()
                held.admitted()
                if (!isFree) mutex.lock()
                lead(session, Fence(key = mutex.key, revision = mutex.revision))
            } finally {
                withContext(NonCancellable) { coordinated { session.close() } }
            }
        }
    }

    private suspend fun lead(session: Session, fence: Fence) {
        coroutineScope {
            val dirty = DirtyServices()
            val watching = launch { watched(dirty) }
            hooks.faults.forgotten()
            panic.begin()
            held.taken(hooks.tasks.map { task -> task.name } + ENDPOINTS)
            val leading = launch { reconciled(fence, dirty) }
            val working = hooks.tasks.map { task -> launch { repeated(task, fence) } }
            try {
                session.awaitDone()
            } finally {
                held.lost()
                hooks.overflow.forgotten()
                val jobs = working + leading + watching
                jobs.forEach { job -> job.cancel() }
            }
        }
    }

    private suspend fun watched(dirty: DirtyServices) {
        coroutineScope {
            launch {
                reopened(dirty) {
                    val changes = caches.instances?.watch(null) ?: instances.watch(null)
                    changes.collect { change -> marked(change, dirty) }
                }
            }
            caches.rollouts?.let { cache ->
                launch { reopened(dirty) { cache.watch(null).collect { change -> markedByRollout(change, dirty) } } }
            }
        }
    }

    private suspend fun reopened(dirty: DirtyServices, collected: suspend () -> Unit) {
        while (true) {
            attempted { collected() }
            dirty.mark(null)
            delay(beat)
        }
    }

    private suspend fun reconciled(fence: Fence, dirty: DirtyServices) {
        var due: Set<String>? = null
        var fullAt = hooks.timeSource.markNow()
        while (true) {
            val isDone = hooks.faults.contained(ENDPOINTS) {
                check(reconcile(fence, due)) { "The registry could not be read or written" }
            }
            if (isDone) held.worked(ENDPOINTS)
            if (due == null) fullAt = hooks.timeSource.markNow() + beat
            due = dirty.next(-fullAt.elapsedNow())
        }
    }

    private suspend fun repeated(task: LeaderTask, fence: Fence) {
        supervisorScope {
            task.begin()
            while (true) {
                val isDone = hooks.faults.contained(task.name) { task.work(this, fence) }
                if (isDone) held.worked(task.name)
                delay(beat)
            }
        }
    }

    private companion object {
        private const val LEADER: String = "/kortex/control-plane/leader"
        private const val ENDPOINTS: String = "endpoints"
    }
}
