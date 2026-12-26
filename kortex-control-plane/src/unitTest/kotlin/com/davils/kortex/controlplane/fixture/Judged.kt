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

package com.davils.kortex.controlplane.fixture

import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.registry.Fence
import com.davils.kortex.controlplane.internal.rollout.RolloutJudge
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.fixture.etcd.BrokenEtcd
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysis
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val STABLE: String = "stable"
private const val CANARY: String = "canary"
private const val NEW_VERSION: String = "2.0.0"
private const val NAME: String = "orders-2"
private const val SILENT: String = "silent"
private const val ELSEWHERE: String = "elsewhere"
private const val INSTANCES: Int = 4
private const val TENTH: Int = 1_000
internal const val HALF: Int = 5_000
internal const val CALLS: Long = 100L
internal const val INTERVAL_SECONDS: Int = 10

private val rollout: ControlPlaneRollout = ControlPlaneRollout(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    canary = NEW_VERSION,
    steps = listOf(ControlPlaneRolloutStep(weight = TENTH), ControlPlaneRolloutStep(weight = HALF)),
    analysis = ControlPlaneRolloutAnalysis(intervalSeconds = INTERVAL_SECONDS, minRequests = CALLS, failureLimit = 2),
)

internal class Judged(
    val parts: Parts,
    val judge: RolloutJudge,
    val clock: Ticking,
    val fence: Fence,
    val etcd: BrokenEtcd,
) {
    suspend fun sampled(stable: Long, canaryErrors: Long, calls: Long) {
        parts.signals.put(
            instance = STABLE,
            lease = null,
            signals = ControlPlaneSignals(requests = calls, errors = stable),
        )
        parts.signals.put(
            instance = CANARY,
            lease = null,
            signals = ControlPlaneSignals(requests = calls, errors = canaryErrors),
        )
    }

    fun successor(clock: Clock = this.clock, report: (ControlPlaneEvent) -> Unit = {}): RolloutJudge = RolloutJudge(
        rollouts = parts.rollouts,
        rolloutCache = parts.rolloutCache,
        instanceCache = parts.instanceCache,
        signals = parts.signals,
        clock = clock,
        report = report,
        timeSource = this.clock.timeSource,
    )

    suspend fun after(seconds: Int, by: RolloutJudge = judge): ControlPlaneRollout {
        clock.now += seconds.seconds
        by.tick(fence)
        return checkNotNull(parts.rollouts.get(NAME).getOrNull()).resource
    }
}

internal suspend fun judged(isBare: Boolean = false, block: suspend CoroutineScope.(Judged) -> Unit) =
    withEtcdParts { parts, broken, _ ->
        coroutineScope {
            val running = listOf(parts.instanceCache, parts.rolloutCache).map { cache -> launch { cache.run() } }
            try {
                parts.instances.put(instanceOf(STABLE))
                val canary = instanceOf(CANARY)
                parts.instances.put(canary.copy(spec = canary.spec.copy(version = NEW_VERSION)))
                parts.instances.put(instanceOf(SILENT))
                parts.instances.put(instanceOf(ELSEWHERE, service = PAYMENTS))
                val bare = rollout.copy(analysis = null)
                parts.rollouts.put(bare.takeIf { isBare } ?: rollout.copy(status = startOf(rollout)))
                awaitThat {
                    parts.instanceCache.snapshot.items.size == INSTANCES &&
                        parts.rolloutCache.snapshot.items.size == 1
                }
                val clock = Ticking(Instant.fromEpochSeconds(1_800_000_000L))
                val judge = RolloutJudge(
                    rollouts = parts.rollouts,
                    rolloutCache = parts.rolloutCache,
                    instanceCache = parts.instanceCache,
                    signals = parts.signals,
                    clock = clock,
                    timeSource = clock.timeSource,
                )
                block(Judged(parts = parts, judge = judge, clock = clock, fence = fenceOf(parts), etcd = broken))
            } finally {
                withContext(NonCancellable) { running.forEach { job -> job.cancelAndJoin() } }
            }
        }
    }
