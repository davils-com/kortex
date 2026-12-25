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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.OPERATOR
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.Ticking
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.internal.controller.ControllerCaches
import com.davils.kortex.controlplane.internal.controller.EndpointController
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneOrigin
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutPhase
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneAbortRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneDeleteRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneGetRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneListRolloutsResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePauseRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePromoteRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlanePutRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneResumeRolloutResponse
import com.davils.kortex.network.api.controlplane.operation.ControlPlaneWatchRolloutsResponse
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val NAME: String = "orders-2"
private const val CANARY: String = "2.0.0"
private const val NEXT_CANARY: String = "3.0.0"
private const val TENTH: Int = 1_000
private const val ALL: Int = 10_000
private const val CALLS: Long = 10L
private const val PARALLEL: Int = 3
private const val ZONE: String = "zone-a"

private val rollout: ControlPlaneRollout = ControlPlaneRollout(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    canary = CANARY,
    steps = listOf(ControlPlaneRolloutStep(weight = TENTH)),
)

private val zoned: ControlPlaneRollout = rollout.copy(
    steps = listOf(ControlPlaneRolloutStep(weight = TENTH, zones = listOf(ZONE))),
)

private val forged: ControlPlaneRolloutStatus =
    ControlPlaneRolloutStatus(phase = ControlPlaneRolloutPhase.PROMOTED, step = 1, weight = ALL)

private suspend fun awaitThat(condition: () -> Boolean) {
    withTimeout(20.seconds) {
        while (!condition()) delay(10.milliseconds)
    }
}

private suspend fun <R> asOperator(block: suspend () -> R): R = withPrincipal(principal(OPERATOR)) { block() }

private suspend fun <R> asOrders(block: suspend () -> R): R = withPrincipal(principal(ORDERS_ID)) { block() }

class RolloutsApiTest : FunSpec({
    context("the rollouts") {
        test("start at their first step whatever status a caller sends, and keep the status of the control plane") {
            withCaches { parts ->
                val api = RolloutsApi { parts }
                val put = asOperator { api.putRollout(NAME, rollout.copy(status = forged)) }
                val written = put.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                written.status?.phase shouldBe ControlPlaneRolloutPhase.PROGRESSING
                written.status?.weight shouldBe TENTH
                val again = asOperator { api.putRollout(NAME, written.copy(status = forged)) }
                val kept = again.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                kept.status?.step shouldBe 0
                asOperator { api.getRollout(NAME, null) }.shouldBeInstanceOf<ControlPlaneGetRolloutResponse.Ok>()
                asOperator {
                    api.listRollouts(
                        null,
                        null,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneListRolloutsResponse.Ok>()
                asOperator { api.watchRollouts(null) }.shouldBeInstanceOf<ControlPlaneWatchRolloutsResponse.Ok>()
                asOrders {
                    api.putRollout(
                        NAME,
                        rollout,
                    )
                }.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Forbidden>()
                asOperator { api.abortRollout(NAME) }.shouldBeInstanceOf<ControlPlaneAbortRolloutResponse.Ok>()
                asOperator { api.deleteRollout(NAME, null) } shouldBe ControlPlaneDeleteRolloutResponse.NoContent
                val bare = parts.rollouts.put(rollout).getOrNull()
                val started = asOperator { api.putRollout(NAME, checkNotNull(bare)) }
                val begun = started.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                begun.status?.weight shouldBe TENTH
            }
        }

        test("start anew with another canary once ended, and refuse one while they run") {
            withCaches { parts ->
                val api = RolloutsApi { parts }
                val first = asOperator { api.putRollout(NAME, rollout) }
                val running = first.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                listOf(running.copy(canary = NEXT_CANARY), running.copy(service = PAYMENTS)).forEach { changed ->
                    asOperator { api.putRollout(NAME, changed) }
                        .shouldBeInstanceOf<ControlPlanePutRolloutResponse.Conflict>()
                }
                asOperator { api.promoteRollout(NAME) }.shouldBeInstanceOf<ControlPlanePromoteRolloutResponse.Ok>()
                val promoted = checkNotNull(parts.rollouts.get(NAME).getOrNull()).resource
                val same = asOperator { api.putRollout(NAME, promoted.copy(status = null)) }
                val kept = same.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                kept.status shouldBe promoted.status
                val next = asOperator { api.putRollout(NAME, kept.copy(canary = NEXT_CANARY)) }
                val begun = next.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                begun.status shouldBe startOf(rollout)
                asOperator { api.abortRollout(NAME) }.shouldBeInstanceOf<ControlPlaneAbortRolloutResponse.Ok>()
                val aborted = checkNotNull(parts.rollouts.get(NAME).getOrNull()).resource
                val again = asOperator { api.putRollout(NAME, aborted.copy(canary = CANARY)) }
                val restarted = again.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                restarted.status shouldBe startOf(rollout)
            }
        }

        test("fit their step and their weight to a plan that got shorter while they run") {
            withCaches { parts ->
                val api = RolloutsApi { parts }
                val long = rollout.copy(steps = listOf(ControlPlaneRolloutStep(weight = 1), rollout.steps.single()))
                val status = forged.copy(phase = ControlPlaneRolloutPhase.PROGRESSING, step = 1, weight = TENTH)
                val stored = checkNotNull(parts.rollouts.put(long.copy(status = status)).getOrNull())
                val short = stored.copy(steps = long.steps.take(1))
                val put = asOperator { api.putRollout(NAME, short) }
                val written = put.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>().body
                written.status?.step shouldBe 0
                written.status?.weight shouldBe 1
            }
        }

        test("run one at a time for a service, also when two are started at once") {
            withCaches { parts ->
                val api = RolloutsApi { parts }
                val names = List(PARALLEL) { index -> "orders-r$index" }
                val answers = coroutineScope {
                    val puts = names.map { name ->
                        async {
                            asOperator { api.putRollout(name, rollout.copy(metadata = ControlPlaneMetadata(name))) }
                        }
                    }
                    puts.awaitAll()
                }
                val started = answers.filterIsInstance<ControlPlanePutRolloutResponse.Ok>()
                started.size shouldBe 1
                answers.filterIsInstance<ControlPlanePutRolloutResponse.Conflict>().size shouldBe PARALLEL - 1
                val elsewhere = rollout.copy(metadata = ControlPlaneMetadata(PAYMENTS), service = PAYMENTS)
                asOperator { api.putRollout(PAYMENTS, elsewhere) }
                    .shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>()
                val running = started.map { answer -> answer.body.metadata }
                asOperator { api.abortRollout(running.single().name) }
                asOperator { api.putRollout(NAME, rollout) }.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>()
            }
        }

        test("keep the signals of an instance only while a rollout of its service progresses") {
            withCaches { parts ->
                val instances = InstancesApi { parts }
                val signals = ControlPlaneSignals(requests = CALLS, errors = 1)
                asOrders { instances.putInstance(FIRST, instanceOf(FIRST)) }
                asOrders { instances.heartbeatInstance(FIRST, signals) }
                parts.signals.all().getOrNull() shouldBe emptyMap()
                parts.rollouts.put(rollout)
                awaitThat {
                    parts.rolloutCache.snapshot.items
                        .isNotEmpty()
                }
                asOrders { instances.heartbeatInstance(FIRST, signals) }
                parts.signals.all().getOrNull() shouldBe mapOf(FIRST to signals)
            }
        }

        test("split the calls to their service in the endpoint slices by their weight") {
            withCaches { parts ->
                parts.instances.put(instanceOf(FIRST))
                parts.rollouts.put(zoned)
                awaitThat {
                    parts.instanceCache.snapshot.items
                        .isNotEmpty() &&
                        parts.rolloutCache.snapshot.items
                            .isNotEmpty()
                }
                val controller = EndpointController(
                    client = parts.client,
                    instances = parts.instances,
                    slices = parts.endpointSlices,
                    leadership = 2.seconds,
                    origin = ControlPlaneOrigin(cell = "default", region = "default"),
                    clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L)),
                    caches = ControllerCaches(rollouts = parts.rolloutCache),
                )
                val key = "/kortex/test/fence".encodeToByteString()
                val marked = parts.client.kv.put(key = key, value = key)
                val fence = Fence(key = key, revision = marked.header.revision)
                controller.reconcile(fence)
                val slices = checkNotNull(parts.endpointSlices.list().getOrNull()).items
                slices.single().split?.weight shouldBe TENTH
                slices.single().split?.canary shouldBe CANARY
                slices.single().split?.zones shouldBe listOf(ZONE)
                val stored = checkNotNull(parts.rollouts.get(NAME).getOrNull()).resource
                parts.rollouts.put(stored.copy(status = forged))
                awaitThat {
                    parts.rolloutCache.snapshot.items.values
                        .single()
                        .status != null
                }
                controller.reconcile(fence)
                val promoted = checkNotNull(parts.endpointSlices.list().getOrNull()).items
                promoted.single().split?.weight shouldBe ALL
                promoted.single().split?.zones shouldBe null
            }
        }

        test("are paused, resumed, promoted and aborted by those allowed to, only from the phases those apply to") {
            withCaches { parts ->
                val api = RolloutsApi { parts }
                asOperator { api.putRollout(NAME, rollout) }.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>()
                asOrders { api.pauseRollout(NAME) }.shouldBeInstanceOf<ControlPlanePauseRolloutResponse.Forbidden>()
                asOperator {
                    api.pauseRollout(
                        "missing",
                    )
                }.shouldBeInstanceOf<ControlPlanePauseRolloutResponse.NotFound>()
                val paused = asOperator { api.pauseRollout(NAME) }
                val pausedStatus = paused.shouldBeInstanceOf<ControlPlanePauseRolloutResponse.Ok>().body.status
                pausedStatus?.phase shouldBe ControlPlaneRolloutPhase.PAUSED
                asOperator { api.pauseRollout(NAME) }.shouldBeInstanceOf<ControlPlanePauseRolloutResponse.Conflict>()
                asOperator {
                    api.deleteRollout(
                        NAME,
                        null,
                    )
                }.shouldBeInstanceOf<ControlPlaneDeleteRolloutResponse.Conflict>()
                asOperator { api.resumeRollout(NAME) }.shouldBeInstanceOf<ControlPlaneResumeRolloutResponse.Ok>()
                asOperator { api.resumeRollout(NAME) }.shouldBeInstanceOf<ControlPlaneResumeRolloutResponse.Conflict>()
                val promoted = asOperator { api.promoteRollout(NAME) }
                val promotedStatus = promoted.shouldBeInstanceOf<ControlPlanePromoteRolloutResponse.Ok>().body.status
                promotedStatus?.weight shouldBe ALL
                asOperator {
                    api.promoteRollout(
                        NAME,
                    )
                }.shouldBeInstanceOf<ControlPlanePromoteRolloutResponse.Conflict>()
                asOperator { api.abortRollout(NAME) }.shouldBeInstanceOf<ControlPlaneAbortRolloutResponse.Conflict>()
                asOperator { api.deleteRollout(NAME, null) } shouldBe ControlPlaneDeleteRolloutResponse.NoContent
                asOperator { api.putRollout(NAME, rollout) }.shouldBeInstanceOf<ControlPlanePutRolloutResponse.Ok>()
                val aborted = asOperator { api.abortRollout(NAME) }
                val abortedStatus = aborted.shouldBeInstanceOf<ControlPlaneAbortRolloutResponse.Ok>().body.status
                abortedStatus?.weight shouldBe 0
            }
        }
    }
})
