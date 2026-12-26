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
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.HALF
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.controlplane.internal.rollout.abortedOf
import com.davils.kortex.controlplane.internal.rollout.promotedOf
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSplit
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val ALL: Int = 10_000
private const val SECOND_VERSION: String = "2.0.0"
private const val THIRD_VERSION: String = "3.0.0"
private const val FOURTH_VERSION: String = "4.0.0"
private const val RELEASES: Int = 8

private fun rolloutTo(version: String, name: String = "orders-$version"): ControlPlaneRollout = ControlPlaneRollout(
    metadata = ControlPlaneMetadata(name = name),
    service = ORDERS,
    canary = version,
    steps = listOf(ControlPlaneRolloutStep(weight = HALF)),
)

private fun memberOf(version: String): ControlPlaneInstance {
    val instance = instanceOf("$FIRST-$version")
    return instance.copy(spec = instance.spec.copy(version = version))
}

private suspend fun Parts.started(rollout: ControlPlaneRollout): ControlPlaneRollout =
    checkNotNull(rollouts.put(rollout.copy(status = startOf(rollout))).getOrNull())

private suspend fun Parts.written(rollout: ControlPlaneRollout): ControlPlaneRollout =
    checkNotNull(rollouts.put(rollout).getOrNull())

private suspend fun Parts.splitAt(
    newest: ControlPlaneRollout,
    versions: List<String> = emptyList(),
): ControlPlaneSplit? {
    awaitThat { rolloutCache.snapshot.items[newest.metadata.name] == newest }
    return Splitting(rolloutCache).splitOf(
        service = ORDERS,
        members = versions.map(::memberOf),
        existing = emptyList(),
    )
}

class SplittingTest : FunSpec({
    context("the split of a service with several rollouts") {
        test("follows the running one whatever ended before it") {
            withCaches { parts ->
                repeat(RELEASES) { release ->
                    val running = parts.started(rolloutTo("1.$release.0"))
                    val split = parts.splitAt(running)
                    split?.canary shouldBe running.canary
                    split?.weight shouldBe HALF
                    val ended = parts.written(
                        checkNotNull(promotedOf(running).takeIf { release % 2 == 0 } ?: abortedOf(running)),
                    )
                    val after = parts.splitAt(ended)
                    after?.canary shouldBe running.canary
                    after?.weight shouldBe (ALL.takeIf { release % 2 == 0 } ?: 0)
                }
            }
        }

        test("keeps an aborted version out while the next one rolls out, is aborted and is promoted") {
            withCaches { parts ->
                parts.written(checkNotNull(abortedOf(parts.started(rolloutTo(SECOND_VERSION)))))
                val third = parts.started(rolloutTo(THIRD_VERSION))
                val versions = listOf("1.0.0", SECOND_VERSION, THIRD_VERSION)
                parts.splitAt(third, versions)?.excluded shouldBe listOf(SECOND_VERSION)
                val aborted = parts.written(checkNotNull(abortedOf(third)))
                val stopped = parts.splitAt(aborted, versions)
                stopped?.canary shouldBe THIRD_VERSION
                stopped?.weight shouldBe 0
                stopped?.excluded shouldBe listOf(SECOND_VERSION)
                val fourth = parts.started(rolloutTo(FOURTH_VERSION))
                parts.splitAt(fourth, versions + FOURTH_VERSION)?.excluded shouldBe
                    listOf(SECOND_VERSION, THIRD_VERSION)
                parts.splitAt(fourth, versions - SECOND_VERSION - THIRD_VERSION)?.excluded shouldBe null
            }
        }

        test("names the zones of its step only while it runs") {
            withCaches { parts ->
                val zones = listOf("zone-a")
                val rollout = rolloutTo(SECOND_VERSION)
                val zoned = rollout.copy(steps = rollout.steps.map { step -> step.copy(zones = zones) })
                val running = parts.started(zoned)
                parts.splitAt(running)?.zones shouldBe zones
                parts.splitAt(parts.written(checkNotNull(abortedOf(running))))?.zones shouldBe null
            }
        }

        test("frees a version once a later rollout to it was promoted") {
            withCaches { parts ->
                parts.written(checkNotNull(abortedOf(parts.started(rolloutTo(SECOND_VERSION)))))
                val again = rolloutTo(version = SECOND_VERSION, name = "orders-again")
                parts.written(checkNotNull(promotedOf(parts.started(again))))
                val third = parts.started(rolloutTo(THIRD_VERSION))
                parts.splitAt(third, listOf(SECOND_VERSION, THIRD_VERSION))?.excluded shouldBe null
            }
        }
    }
})
