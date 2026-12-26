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

package com.davils.kortex.controlplane.internal.staged

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.fenceOf
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.fixture.withStoppedCaches
import com.davils.kortex.controlplane.internal.api.ConfigsApi
import com.davils.kortex.controlplane.internal.api.InstancesApi
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Kinds
import com.davils.kortex.controlplane.internal.registry.RegistryLimits
import com.davils.kortex.controlplane.internal.registry.encoded
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAcknowledgement
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStaging
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutConfigResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val NAME: String = "orders-clients"
private const val PADDING_BYTES: Int = 14
private const val INTERVAL_SECONDS: Int = 10

private val staged: ControlPlaneConfig = ControlPlaneConfig(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    section = "clients",
    patch = mapOf("ejectionFailures" to JsonPrimitive(5)),
    staged = ControlPlaneStaging(steps = listOf(10_000), intervalSeconds = INTERVAL_SECONDS),
)

private fun appliedOf(isApplied: Boolean, generation: Long): ControlPlaneSignals = ControlPlaneSignals(
    requests = 0L,
    errors = 0L,
    applied = listOf(ControlPlaneAcknowledgement(config = NAME, generation = generation, applied = isApplied)),
)

private suspend fun Parts.stored(): ControlPlaneConfig {
    val held = checkNotNull(configs.get(NAME).getOrNull())
    return held.resource
}

private suspend fun Parts.acknowledged(instance: String, isApplied: Boolean = true) {
    val generation = checkNotNull(stored().status).generation
    signals.put(instance = instance, lease = null, signals = appliedOf(isApplied, generation))
}

private suspend fun Parts.staging(vararg instances: String): ControlPlaneConfig {
    instances.forEach { name -> this.instances.put(instanceOf(name)) }
    val put = configs.put(stagedOf(body = staged, stored = null, revision = 0L))
    awaitThat { configCache.snapshot.items.isNotEmpty() && instanceCache.snapshot.items.size == instances.size }
    return checkNotNull(put.getOrNull())
}

private suspend fun Parts.phase(): ControlPlaneStagingStatusPhase? {
    val held = configs.get(NAME)
    val stored = held.getOrNull()?.resource
    return stored?.status?.phase
}

private suspend fun Parts.canary(): String? {
    val held = configs.get(NAME)
    val stored = held.getOrNull()?.resource
    return stored?.status?.canary
}

class StagedControllerTest : FunSpec({
    context("a staged config that was deleted while the cache of the leader still holds it") {
        test("is not written again") {
            val events = mutableListOf<ControlPlaneEvent>()
            withStoppedCaches(
                report = { event -> events += event },
                seen = { parts -> parts.staging(FIRST) },
            ) { parts ->
                parts.configs.delete(name = NAME, version = null)
                StagedController(parts = parts, clock = Clock.System).tick(fenceOf(parts))
                parts.configs.get(NAME) shouldBe Outcome.Failure(ControlPlaneFailure.Missing)
            }
            events.filterIsInstance<ControlPlaneEvent.LeaderWorkFailed>() shouldBe emptyList()
        }
    }

    context("the staging of a config") {
        test("follows the acknowledgements of the heartbeats to its promotion or back to the stable patch") {
            val events = mutableListOf<ControlPlaneEvent>()
            withCaches(report = { event -> events += event }) { parts ->
                val instances = InstancesApi { parts }
                withPrincipal(principal(ORDERS_ID)) {
                    instances.putInstance(FIRST, instanceOf(FIRST))
                    instances.putInstance(SECOND, instanceOf(SECOND))
                }
                val configs = ConfigsApi { parts }
                val put = withPrincipal(principal(OPERATOR)) { configs.putConfig(NAME, staged) }
                val written = put.shouldBeInstanceOf<ControlPlanePutConfigResponse.Ok>().body
                val generation = checkNotNull(written.status).generation
                awaitThat {
                    parts.configCache.snapshot.items.values
                        .any(::isProgressing)
                }
                awaitThat { parts.instanceCache.snapshot.items.size == 2 }
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = StagedController(parts = parts, clock = clock, timeSource = clock.timeSource)
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.canary() shouldBe FIRST
                withPrincipal(principal(ORDERS_ID)) {
                    instances.heartbeatInstance(
                        FIRST,
                        appliedOf(isApplied = true, generation),
                    )
                }
                clock.now += INTERVAL_SECONDS.seconds
                controller.tick(fence)
                withPrincipal(principal(ORDERS_ID)) {
                    instances.heartbeatInstance(
                        SECOND,
                        appliedOf(isApplied = true, generation),
                    )
                }
                clock.now += INTERVAL_SECONDS.seconds
                controller.tick(fence)
                parts.phase() shouldBe ControlPlaneStagingStatusPhase.PROMOTED
                awaitThat {
                    parts.configCache.snapshot.items.values
                        .none(::isProgressing)
                }
                controller.tick(fence)
                val again = withPrincipal(principal(OPERATOR)) {
                    val current = checkNotNull(parts.configs.get(NAME).getOrNull()).resource
                    configs.putConfig(NAME, staged.copy(metadata = current.metadata))
                }
                val rewritten = again.shouldBeInstanceOf<ControlPlanePutConfigResponse.Ok>().body
                val next = checkNotNull(rewritten.status).generation
                (next > generation) shouldBe true
                awaitThat {
                    parts.configCache.snapshot.items.values
                        .any(::isProgressing)
                }
                val refusal = appliedOf(isApplied = false, next)
                withPrincipal(principal(ORDERS_ID)) { instances.heartbeatInstance(SECOND, refusal) }
                controller.tick(fence)
                parts.phase() shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
            }
            val moved = events.filterIsInstance<ControlPlaneEvent.StagingTransitioned>()
            moved.map { event -> event.phase } shouldBe
                listOf(ControlPlaneStagingStatusPhase.PROMOTED, ControlPlaneStagingStatusPhase.ROLLED_BACK)
        }

        test("tells once that its status cannot be written because the config is as large as an entry may be") {
            val events = mutableListOf<ControlPlaneEvent>()
            withCaches(report = { event -> events += event }) { parts ->
                parts.instances.put(instanceOf(FIRST))
                val started = stagedOf(body = staged, stored = null, revision = 0L)
                val room = RegistryLimits.MAX_VALUE_BYTES - Kinds.configs.encoded(started).size
                val padding = "padding" to JsonPrimitive("x".repeat(room - PADDING_BYTES))
                parts.configs.put(started.copy(patch = staged.patch + padding)).shouldBeInstanceOf<Outcome.Success<*>>()
                awaitThat {
                    NAME in parts.configCache.snapshot.items && FIRST in parts.instanceCache.snapshot.items
                }
                val controller = StagedController(parts = parts, clock = Clock.System)
                repeat(2) { controller.tick(fenceOf(parts)) }
                val failed = events.filterIsInstance<ControlPlaneEvent.LeaderWorkFailed>()
                failed.map(Any::toString) shouldBe
                    listOf("LeaderWorkFailed(configs, $NAME)")
            }
        }

        test("reports no transition that etcd did not take") {
            val events = mutableListOf<ControlPlaneEvent>()
            withCaches(report = { event -> events += event }) { parts ->
                parts.instances.put(instanceOf(FIRST))
                parts.configs.put(stagedOf(body = staged, stored = null, revision = 0L))
                awaitThat {
                    parts.configCache.snapshot.items.values
                        .any(::isProgressing) &&
                        parts.instanceCache.snapshot.items.size == 1
                }
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = StagedController(parts = parts, clock = clock, timeSource = clock.timeSource)
                val fence = fenceOf(parts)
                controller.tick(fence)
                val refusal = appliedOf(isApplied = false, generation = 1L)
                parts.signals.put(instance = FIRST, lease = null, signals = refusal)
                val broken = parts.client as BrokenEtcd
                broken.failing = setOf("txn")
                controller.tick(fence)
                broken.failing = emptySet()
                parts.phase() shouldBe ControlPlaneStagingStatusPhase.PROGRESSING
                events.filterIsInstance<ControlPlaneEvent.StagingTransitioned>() shouldBe emptyList()
                controller.tick(fence)
                parts.phase() shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
            }
        }

        test("waits while nothing is staged, etcd fails or the config is gone, and counts only ready instances") {
            withCaches { parts ->
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = StagedController(parts = parts, clock = clock, timeSource = clock.timeSource)
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.instances.put(instanceOf(FIRST, isReady = false))
                parts.instances.put(instanceOf(SECOND, service = "payments"))
                parts.configs.put(stagedOf(body = staged, stored = null, revision = 0L))
                awaitThat {
                    parts.configCache.snapshot.items.values
                        .any(::isProgressing)
                }
                awaitThat { parts.instanceCache.snapshot.items.size == 2 }
                controller.tick(fence)
                parts.canary() shouldBe null
                val broken = parts.client as BrokenEtcd
                broken.isBroken = true
                controller.tick(fence)
                broken.isBroken = false
                parts.configs.delete(name = NAME, version = null)
                controller.tick(fence)
                parts.canary() shouldBe null
            }
        }

        test("falls back when its canary fails and moves no step on meanwhile, also with an old word") {
            withCaches { parts ->
                parts.staging(FIRST, SECOND)
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = StagedController(parts = parts, clock = clock, timeSource = clock.timeSource)
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.acknowledged(FIRST)
                parts.instances.delete(name = FIRST, version = null)
                awaitThat { FIRST !in parts.instanceCache.snapshot.items }
                clock.now += INTERVAL_SECONDS.seconds
                controller.tick(fence)
                parts.stored().status?.step shouldBe 0
                clock.now += parts.instanceTtl * 2
                controller.tick(fence)
                parts.phase() shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
            }
        }

        test("falls back when an instance of a later step vanishes, unless it said that it stops") {
            listOf(false to ControlPlaneStagingStatusPhase.ROLLED_BACK, true to ControlPlaneStagingStatusPhase.PROMOTED)
                .forEach { (isStopping, expected) ->
                    withCaches { parts ->
                        parts.staging(FIRST, SECOND)
                        val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                        val controller = StagedController(parts = parts, clock = clock, timeSource = clock.timeSource)
                        val fence = fenceOf(parts)
                        controller.tick(fence)
                        parts.acknowledged(FIRST)
                        clock.now += INTERVAL_SECONDS.seconds
                        controller.tick(fence)
                        parts.stored().status?.step shouldBe 1
                        val second = checkNotNull(parts.instances.get(SECOND).getOrNull()).resource
                        val stopping = second.copy(status = second.status.copy(terminating = true))
                        if (isStopping) parts.instances.put(stopping)
                        awaitThat {
                            val seen = parts.instanceCache.snapshot.items[SECOND]
                            seen?.run { status.terminating == true } == isStopping
                        }
                        controller.tick(fence)
                        parts.instances.delete(name = SECOND, version = null)
                        awaitThat { SECOND !in parts.instanceCache.snapshot.items }
                        repeat(2) {
                            controller.tick(fence)
                            clock.now += parts.instanceTtl * 2
                        }
                        controller.tick(fence)
                        parts.phase() shouldBe expected
                    }
                }
        }

        test("counts its interval anew under a new leader and waits for the caches") {
            withCaches { parts ->
                parts.staging(FIRST)
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val controller = StagedController(parts = parts, clock = clock, timeSource = clock.timeSource)
                val fence = fenceOf(parts)
                controller.tick(fence)
                parts.acknowledged(FIRST)
                clock.now += INTERVAL_SECONDS.seconds
                controller.begin()
                controller.tick(fence)
                parts.stored().status?.step shouldBe 0
                clock.now += INTERVAL_SECONDS.seconds
                controller.tick(fence)
                parts.stored().status?.step shouldBe 1
            }
            withParts { parts, _ ->
                parts.instances.put(instanceOf(FIRST))
                parts.configs.put(stagedOf(body = staged, stored = null, revision = 0L))
                StagedController(parts = parts, clock = Clock.System).tick(fenceOf(parts))
                parts.canary() shouldBe null
            }
        }

        test("does not count the word on an earlier staging after the config was deleted or written without stages") {
            withCaches { parts ->
                val configs = ConfigsApi { parts }

                suspend fun written(body: ControlPlaneConfig): ControlPlaneConfig {
                    val put = withPrincipal(principal(OPERATOR)) { configs.putConfig(NAME, body) }
                    return put.shouldBeInstanceOf<ControlPlanePutConfigResponse.Ok>().body
                }
                val first = written(staged)
                parts.configs.delete(name = NAME, version = null)
                val second = written(staged)
                val plain = written(staged.copy(metadata = second.metadata, staged = null))
                val third = written(staged.copy(metadata = plain.metadata))
                val generations = listOf(first, second, third).map { config -> config.status?.generation }
                generations.toSet().size shouldBe generations.size
                generations shouldBe generations.sortedBy { generation -> generation }
            }
        }
    }
})
