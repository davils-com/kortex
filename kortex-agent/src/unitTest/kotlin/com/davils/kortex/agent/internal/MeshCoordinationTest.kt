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

package com.davils.kortex.agent.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.agent.fixture.FakeCoordination
import com.davils.kortex.agent.fixture.withFakes
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.network.api.controlplane.client.ControlPlaneCoordinationClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 60_000L
private const val LEASE: String = "kron.default"
private const val UNDERSCORED: String = "daily_report"
private const val KEY: String = "key"
private const val VALUE: String = "value"
private const val PATIENCE: Long = 10_000L
private const val POLL: Long = 20L

private suspend fun campaignUntilAsked(coordination: MeshCoordination, fake: FakeCoordination): List<Leadership> {
    val seen = ConcurrentLinkedQueue<Leadership>()
    val before = fake.acquired.get()
    coroutineScope {
        val campaigning = launch {
            val leaderships = coordination.campaign(lease = LEASE, holder = "a", ttl = 3.seconds)
            leaderships.collect(seen::add)
        }
        withTimeout(PATIENCE) {
            while (fake.acquired.get() <= before + 1) delay(POLL)
        }
        campaigning.cancel()
    }
    return seen.toList()
}

class MeshCoordinationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a name the control plane never accepts") {
        test("fails a campaign at once instead of waiting forever") {
            withFakes { api ->
                val client = ControlPlaneCoordinationClient(api)
                val coordination = MeshCoordination(client = client, writes = client, timeSource = TimeSource.Monotonic)
                listOf(UNDERSCORED, "Report", "report.", "-report").forEach { lease ->
                    shouldThrow<IllegalArgumentException> {
                        coordination.campaign(lease = lease, holder = "a", ttl = 3.seconds)
                    }
                }
                shouldThrow<IllegalArgumentException> {
                    coordination.campaign(lease = LEASE, holder = "a b", ttl = 3.seconds)
                }
            }
        }

        test("fails the flow when only the control plane refuses it") {
            val fake = FakeCoordination()
            withFakes(coordination = fake) { api ->
                val client = ControlPlaneCoordinationClient(api)
                val coordination = MeshCoordination(client = client, writes = client, timeSource = TimeSource.Monotonic)
                fake.code = ControlPlaneErrorCode.INVALID
                shouldThrow<IllegalArgumentException> {
                    coordination.campaign(lease = LEASE, holder = "a", ttl = 3.seconds).collect { }
                }
            }
        }

        test("is invalid for a record and not a disruption") {
            withFakes { api ->
                val client = ControlPlaneCoordinationClient(api)
                val coordination = MeshCoordination(client = client, writes = client, timeSource = TimeSource.Monotonic)
                val invalid = Outcome.Failure(CoordinationFailure.Invalid)
                coordination.load(lease = UNDERSCORED, key = KEY) shouldBe invalid
                coordination.remove(lease = UNDERSCORED, fence = Fence(1L), key = KEY) shouldBe invalid
            }
        }
    }

    context("the coordination of a service over the control plane") {
        test("campaigns, claims and keeps records and names every answer of the control plane") {
            val fake = FakeCoordination()
            withFakes(coordination = fake) { api ->
                val client = ControlPlaneCoordinationClient(api)
                val coordination = MeshCoordination(client = client, writes = client, timeSource = TimeSource.Monotonic)
                coordination.toString() shouldBe "MeshCoordination"
                shouldThrow<IllegalArgumentException> {
                    coordination.campaign(
                        lease = LEASE,
                        holder = "a",
                        ttl = 1.seconds,
                    )
                }
                val fence = Fence(FakeCoordination.FENCE)
                val leading = coordination.campaign(lease = LEASE, holder = "a", ttl = 3.seconds)
                leading.take(2).toList() shouldBe listOf(Leadership.Following, Leadership.Leading(fence))
                fake.released shouldBe FakeCoordination.FENCE
                fake.code = ControlPlaneErrorCode.CONFLICT
                campaignUntilAsked(coordination, fake) shouldBe listOf(Leadership.Following)
                fake.code = null
                coordination.claim(
                    lease = LEASE,
                    fence = fence,
                    key = KEY,
                    retention = 1.minutes,
                ) shouldBe Outcome.Success(Claim.CLAIMED)
                coordination.load(lease = LEASE, key = KEY) shouldBe Outcome.Success(KEY)
                coordination.save(
                    lease = LEASE,
                    fence = fence,
                    key = KEY,
                    value = VALUE,
                ) shouldBe Outcome.Success(Unit)
                coordination.remove(lease = LEASE, fence = fence, key = KEY) shouldBe Outcome.Success(Unit)
                val claims = mapOf(
                    ControlPlaneErrorCode.CONFLICT to Outcome.Success(Claim.TAKEN),
                    ControlPlaneErrorCode.FENCED to Outcome.Failure(CoordinationFailure.Fenced),
                    ControlPlaneErrorCode.INVALID to Outcome.Failure(CoordinationFailure.Invalid),
                    ControlPlaneErrorCode.DENIED to Outcome.Failure(CoordinationFailure.Denied),
                    ControlPlaneErrorCode.INDETERMINATE to Outcome.Failure(CoordinationFailure.Indeterminate),
                    ControlPlaneErrorCode.UNAVAILABLE to Outcome.Failure(CoordinationFailure.Unavailable),
                )
                claims.forEach { (code, expected) ->
                    fake.code = code
                    coordination.claim(
                        lease = LEASE,
                        fence = fence,
                        key = KEY,
                        retention = 1.minutes,
                    ) shouldBe expected
                }
                val loads = mapOf(
                    ControlPlaneErrorCode.MISSING to Outcome.Success(null),
                    ControlPlaneErrorCode.DENIED to Outcome.Failure(CoordinationFailure.Denied),
                    ControlPlaneErrorCode.UNAVAILABLE to Outcome.Failure(CoordinationFailure.Unavailable),
                )
                loads.forEach { (code, expected) ->
                    fake.code = code
                    coordination.load(lease = LEASE, key = KEY) shouldBe expected
                }
                val saves = mapOf(
                    ControlPlaneErrorCode.FENCED to Outcome.Failure(CoordinationFailure.Fenced),
                    ControlPlaneErrorCode.INVALID to Outcome.Failure(CoordinationFailure.Invalid),
                    ControlPlaneErrorCode.DENIED to Outcome.Failure(CoordinationFailure.Denied),
                    ControlPlaneErrorCode.INDETERMINATE to Outcome.Failure(CoordinationFailure.Indeterminate),
                    ControlPlaneErrorCode.UNAVAILABLE to Outcome.Failure(CoordinationFailure.Unavailable),
                )
                saves.forEach { (code, expected) ->
                    fake.code = code
                    coordination.save(lease = LEASE, fence = fence, key = KEY, value = VALUE) shouldBe expected
                }
                val removes = mapOf(
                    ControlPlaneErrorCode.INDETERMINATE to Outcome.Failure(CoordinationFailure.Indeterminate),
                    ControlPlaneErrorCode.FENCED to Outcome.Failure(CoordinationFailure.Fenced),
                    ControlPlaneErrorCode.DENIED to Outcome.Failure(CoordinationFailure.Denied),
                    ControlPlaneErrorCode.UNAVAILABLE to Outcome.Failure(CoordinationFailure.Unavailable),
                )
                removes.forEach { (code, expected) ->
                    fake.code = code
                    coordination.remove(lease = LEASE, fence = fence, key = KEY) shouldBe expected
                }
                fake.code = null
                fake.isFailing = true
                coordination.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.minutes) shouldBe
                    Outcome.Failure(CoordinationFailure.Indeterminate)
                coordination.load(lease = LEASE, key = KEY) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                coordination.save(lease = LEASE, fence = fence, key = KEY, value = VALUE) shouldBe
                    Outcome.Failure(CoordinationFailure.Indeterminate)
                coordination.remove(lease = LEASE, fence = fence, key = KEY) shouldBe
                    Outcome.Failure(CoordinationFailure.Indeterminate)
                campaignUntilAsked(coordination, fake) shouldBe listOf(Leadership.Following)
            }
        }
    }
})
