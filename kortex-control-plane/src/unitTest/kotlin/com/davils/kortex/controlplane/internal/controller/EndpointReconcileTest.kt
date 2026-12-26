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

import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.GaugePoint
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.judged
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.cache.Cache
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.rollout.isEnded
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpointSlice
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val CELL: String = "default"
private const val OMITTED_METER: String = "kortex.controlplane.endpoints.omitted"
private const val OTHER_CELL: String = "other"
private const val ELSEWHERE: String = "orders-elsewhere"

private val origin: ControlPlaneOrigin = ControlPlaneOrigin(cell = CELL, region = CELL)
private val names: List<String> = listOf("a", "b", "c", "d")

private suspend fun fenceOf(parts: Parts): Fence {
    val key = "/kortex/test/fence".encodeToByteString()
    val written = parts.client.kv.put(key = key, value = key)
    return Fence(key = key, revision = written.header.revision)
}

private suspend fun endpointsOf(parts: Parts, isStale: Boolean): List<String> {
    val listed = checkNotNull(parts.endpointSlices.list().getOrNull()).items
    val own = listed.filter { slice -> slice.service == ORDERS && slice.origin.cell == CELL }
    val endpoints = own.flatMap { slice -> slice.endpoints }
    return endpoints.filter { endpoint -> endpoint.conditions.stale == isStale }.map { endpoint -> endpoint.instance }
}

private suspend fun splitOf(parts: Parts, service: String): ControlPlaneSplit? {
    val listed = checkNotNull(parts.endpointSlices.list().getOrNull()).items
    return listed.single { slice -> slice.service == service }.split
}

private suspend fun sliceNames(parts: Parts): List<String> {
    val listed = checkNotNull(parts.endpointSlices.list().getOrNull()).items
    return listed.map { slice -> slice.metadata.name }
}

private suspend fun Parts.listedIn(cell: String): List<String> {
    val listed = checkNotNull(endpointSlices.list().getOrNull()).items
    val own = listed.filter { slice -> slice.origin.cell == cell }
    val names = own.flatMap { slice -> slice.endpoints.map { endpoint -> endpoint.instance } }
    return names.sorted()
}

private fun foreignSliceOf(name: String, cell: String): ControlPlaneEndpointSlice {
    val conditions = ControlPlaneConditions(serving = true, stale = false)
    return ControlPlaneEndpointSlice(
        metadata = ControlPlaneMetadata(name = name),
        service = ORDERS,
        origin = ControlPlaneOrigin(cell = cell, region = cell),
        endpoints = listOf(ControlPlaneSliceEndpoint(instance = "z", conditions = conditions)),
    )
}

class EndpointReconcileTest : FunSpec({
    context("a reconcile of the endpoint controller") {
        test("of the dirty services rewrites only their slices and leaves the others for the next full pass") {
            withParts { parts, _ ->
                val controller = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                )
                val fence = fenceOf(parts)
                parts.instances.put(instanceOf("a"))
                parts.instances.put(instanceOf(name = "p", service = PAYMENTS))
                controller.reconcile(fence = fence, dirty = setOf(ORDERS))
                val written = checkNotNull(parts.endpointSlices.list().getOrNull()).items
                written.map { slice -> slice.service } shouldBe listOf(ORDERS)
                controller.reconcile(fence)
                val all = checkNotNull(parts.endpointSlices.list().getOrNull()).items
                all.map { slice -> slice.service }.toSet() shouldBe setOf(ORDERS, PAYMENTS)
            }
        }

        test("writes the slices again once their cell belongs to another region") {
            withParts { parts, _ ->
                val fence = fenceOf(parts)
                parts.instances.put(instanceOf(name = "a", ttlSeconds = 60))
                listOf(CELL, "eu", "eu").forEach { region ->
                    val controller = EndpointController(
                        client = parts.client,
                        instances = parts.instances,
                        slices = parts.endpointSlices,
                        leadership = 2.seconds,
                        origin = origin.copy(region = region),
                        clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                    )
                    controller.reconcile(fence) shouldBe true
                    val listed = checkNotNull(parts.endpointSlices.list().getOrNull()).items
                    listed.map { slice -> slice.origin.region } shouldBe listOf(region)
                }
            }
        }

        test("tells once that a service has more ready instances than its slices take, and counts them") {
            withParts { parts, _ ->
                val events = mutableListOf<ControlPlaneEvent>()
                val hooks = ControllerHooks(
                    report = { event -> events += event },
                    packing = Packing(perSlice = 1, maxSlices = 1),
                )
                val meters = meterRegistry()
                meters.observeOverflow(hooks.overflow)
                val controller = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                    hooks = hooks,
                )
                val fence = fenceOf(parts)
                parts.instances.put(instanceOf("a"))
                parts.instances.put(instanceOf("b"))
                repeat(2) { controller.reconcile(fence) }
                val omitted = events.filterIsInstance<ControlPlaneEvent.EndpointsOmitted>()
                omitted.map { event -> event.service to event.count } shouldBe listOf(ORDERS to 1)
                val families = meters.snapshot().families
                val family = families.single { found -> found.descriptor.name.value == OMITTED_METER }
                family.points.map { point -> (point as GaugePoint).value } shouldBe listOf(1.0)
                val left = checkNotNull(parts.instances.get("b").getOrNull()).resource
                parts.instances.put(left.copy(status = left.status.copy(ready = false)))
                controller.reconcile(fence)
                hooks.overflow.counts shouldBe emptyMap()
            }
        }

        test("keeps lost instances stale, holds them in a panic and drops them after the retention, half at a time") {
            withParts { parts, _ ->
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val events = mutableListOf<ControlPlaneEvent>()
                val controller = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = clock,
                    hooks = ControllerHooks(report = { event -> events += event }, timeSource = clock.timeSource),
                )
                val fence = fenceOf(parts)
                names.forEach { name -> parts.instances.put(instanceOf(name)) }
                controller.reconcile(fence)
                controller.reconcile(fence)
                endpointsOf(parts, isStale = false) shouldBe names
                names.drop(1).forEach { name -> parts.instances.delete(name, null) }
                controller.reconcile(fence)
                endpointsOf(parts, isStale = true) shouldBe names.drop(1)
                clock.now += 3.minutes
                controller.reconcile(fence)
                endpointsOf(parts, isStale = true).size shouldBe names.size - 1
                clock.now += 3.minutes
                controller.reconcile(fence)
                endpointsOf(parts, isStale = true).size shouldBe 1
                controller.reconcile(fence)
                endpointsOf(parts, isStale = true) shouldBe emptyList()
                val stored = checkNotNull(parts.instances.get(names.first()).getOrNull()).resource
                parts.instances.put(stored.copy(status = stored.status.copy(ready = false)))
                controller.reconcile(fence)
                endpointsOf(parts, isStale = false) shouldBe emptyList()
                sliceNames(parts) shouldBe emptyList()
                events.map { event -> event.toString() } shouldBe listOf(
                    "PanicEntered(ready=1, previous=4)",
                    "PanicExited",
                    "PanicEntered(ready=0, previous=1)",
                )
            }
        }

        test("holds the instances that vanish one after the other, also under a new leader") {
            withParts { parts, _ ->
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))

                fun leader() = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = clock,
                    hooks = ControllerHooks(timeSource = clock.timeSource),
                )
                val fence = fenceOf(parts)
                names.forEach { name -> parts.instances.put(instanceOf(name)) }
                val first = leader()
                first.reconcile(fence)
                val leaders = listOf(first, first, leader())
                val losses = names.drop(1).zip(leaders)
                losses.forEach { (name, leader) ->
                    parts.instances.delete(name, null)
                    clock.now += 1.seconds
                    leader.reconcile(fence)
                }
                clock.now += 3.minutes
                leaders.last().reconcile(fence)
                endpointsOf(parts, isStale = true) shouldBe names.drop(1)
            }
        }

        test("reads from the caches once they synced and saw its own writes") {
            withParts { parts, broken ->
                coroutineScope {
                    val running = listOf(parts.instanceCache, parts.sliceCache).map { cache -> launch { cache.run() } }
                    try {
                        val controller = EndpointController(
                            client = parts.client,
                            instances = parts.instances,
                            slices = parts.endpointSlices,
                            leadership = 2.seconds,
                            origin = origin,
                            clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                            caches = ControllerCaches(instances = parts.instanceCache, slices = parts.sliceCache),
                        )
                        val fence = fenceOf(parts)
                        controller.reconcile(fence)
                        names.forEach { name -> parts.instances.put(instanceOf(name)) }
                        withTimeout(20.seconds) {
                            while (parts.instanceCache.snapshot.items.size < names.size) delay(10.milliseconds)
                        }
                        controller.reconcile(fence)
                        controller.reconcile(fence)
                        endpointsOf(parts, isStale = false) shouldBe names
                        broken.isBroken = true
                        controller.reconcile(fence)
                        broken.isBroken = false
                    } finally {
                        withContext(NonCancellable) { running.forEach { job -> job.cancelAndJoin() } }
                    }
                }
            }
        }

        test("tells the callers of a service how its rollout splits them, in its zones only while it progresses") {
            judged(isBare = true) { given ->
                val parts = given.parts
                val controller = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = given.clock,
                    caches = ControllerCaches(rollouts = parts.rolloutCache),
                )
                controller.reconcile(given.fence)
                splitOf(parts, PAYMENTS) shouldBe null
                val bare = parts.rolloutCache.snapshot.items.values
                    .single()
                splitOf(parts, ORDERS)?.weight shouldBe startOf(bare).weight
                val zoned = bare.steps.map { step -> step.copy(zones = listOf(CELL)) }
                val progressing = bare.copy(steps = zoned, status = startOf(bare))
                parts.rollouts.put(progressing)
                awaitThat {
                    parts.rolloutCache.snapshot.items.values
                        .single()
                        .status != null
                }
                controller.reconcile(given.fence)
                splitOf(parts, ORDERS)?.zones shouldBe listOf(CELL)
                val status = startOf(bare).copy(step = zoned.size, phase = ControlPlaneRolloutPhase.PROMOTED)
                val current = parts.rolloutCache.snapshot.items.values
                    .single()
                parts.rollouts.put(current.copy(status = status))
                awaitThat {
                    parts.rolloutCache.snapshot.items.values
                        .all(::isEnded)
                }
                controller.reconcile(given.fence)
                splitOf(parts, ORDERS)?.zones shouldBe null
            }
        }

        test("moves the slices of a renamed cell and keeps the former ones for a while, without what takes no calls") {
            withParts { parts, _ ->
                coroutineScope {
                    val running = launch { parts.peeringCache.run() }
                    awaitThat { parts.peeringCache.isSynced }
                    val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                    val fence = fenceOf(parts)

                    fun controllerOf(place: ControlPlaneOrigin): EndpointController = EndpointController(
                        client = parts.client,
                        instances = parts.instances,
                        slices = parts.endpointSlices,
                        leadership = 2.seconds,
                        origin = place,
                        clock = clock,
                        caches = ControllerCaches(peerings = parts.peeringCache),
                    )
                    val renamed = ControlPlaneOrigin(cell = OTHER_CELL, region = OTHER_CELL)
                    listOf("a", "b", "c", "d").forEach { name -> parts.instances.put(instanceOf(name)) }
                    controllerOf(origin).reconcile(fence)
                    val moved = controllerOf(renamed)
                    moved.reconcile(fence)
                    parts.listedIn(CELL) shouldBe listOf("a", "b", "c", "d")
                    parts.listedIn(OTHER_CELL) shouldBe listOf("a", "b", "c", "d")
                    val known = checkNotNull(parts.instances.get("c").getOrNull()).resource
                    val stopping = instanceOf(name = "c", isReady = false, version = known.metadata.resourceVersion)
                    parts.instances.put(stopping).shouldBeInstanceOf<Outcome.Success<*>>()
                    moved.reconcile(fence)
                    parts.listedIn(CELL) shouldBe listOf("a", "b", "d")
                    parts.listedIn(OTHER_CELL) shouldBe listOf("a", "b", "d")
                    parts.instances.delete(name = "b", version = null)
                    moved.reconcile(fence)
                    parts.listedIn(CELL) shouldBe listOf("a", "d")
                    clock.now += 3.minutes
                    moved.reconcile(fence)
                    parts.listedIn(CELL) shouldBe emptyList()
                    parts.listedIn(OTHER_CELL) shouldBe listOf("a", "d")
                    controllerOf(renamed.copy(region = "elsewhere")).reconcile(fence)
                    val slices = checkNotNull(parts.endpointSlices.list().getOrNull()).items
                    slices.map { slice -> slice.origin.region } shouldBe listOf("elsewhere")
                    running.cancelAndJoin()
                }
            }
        }

        test("drops a slice of its cell whose name it cannot read and leaves the slices of other cells") {
            withParts { parts, _ ->
                val controller = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                )
                parts.endpointSlices.put(foreignSliceOf(name = "orders", cell = CELL))
                parts.endpointSlices.put(foreignSliceOf(name = ELSEWHERE, cell = OTHER_CELL))
                controller.reconcile(fenceOf(parts))
                val kept = sliceNames(parts)
                kept.contains("orders") shouldBe false
                kept.contains(ELSEWHERE) shouldBe true
                endpointsOf(parts, isStale = true) shouldBe listOf("z")
            }
        }

        test("says that it is not done while etcd refuses its writes, and writes them with the next pass") {
            withParts { parts, broken ->
                val events = mutableListOf<ControlPlaneEvent>()
                val controller = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                    hooks = ControllerHooks(report = { event -> events += event }),
                )
                val fence = fenceOf(parts)
                parts.instances.put(instanceOf("a"))
                broken.failing = setOf("txn")
                controller.reconcile(fence) shouldBe false
                broken.failing = setOf("range")
                controller.reconcile(fence) shouldBe false
                broken.failing = emptySet()
                controller.reconcile(fence) shouldBe true
                endpointsOf(parts, isStale = false) shouldBe listOf("a")
                events shouldBe emptyList()
            }
        }

        test("keeps the split of a service while it cannot know the rollouts") {
            judged(isBare = true) { given ->
                val parts = given.parts

                fun controllerWith(rollouts: Cache<ControlPlaneRollout>) = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = origin,
                    clock = given.clock,
                    caches = ControllerCaches(rollouts = rollouts),
                )
                controllerWith(parts.rolloutCache).reconcile(given.fence)
                val split = checkNotNull(splitOf(parts, ORDERS))
                val unsynced = Cache(namespace = parts.client, kind = Kinds.rollouts)
                controllerWith(unsynced).reconcile(given.fence) shouldBe true
                splitOf(parts, ORDERS) shouldBe split
            }
        }
    }
})
