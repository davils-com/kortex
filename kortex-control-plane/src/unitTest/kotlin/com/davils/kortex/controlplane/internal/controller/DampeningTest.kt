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

import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConditions
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSliceEndpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private val now: Instant = Instant.fromEpochSeconds(1_800_000_000L)
private val policy: DampeningPolicy = DampeningPolicy()

private fun known(name: String, staleSince: Instant? = null): ControlPlaneSliceEndpoint {
    val conditions = ControlPlaneConditions(
        serving = staleSince == null,
        stale = staleSince != null,
        staleSince = staleSince?.toEpochMilliseconds(),
    )
    return ControlPlaneSliceEndpoint(instance = name, conditions = conditions)
}

class DampeningTest : FunSpec({
    context("the endpoints of a service") {
        test("are its ready instances that do not stop, and an instance that stops or is not ready leaves at once") {
            val stopping = instanceOf("b").let { found -> found.copy(status = found.status.copy(terminating = true)) }
            val next = Dampening.next(
                previous = listOf(known("a"), known("b"), known("c")),
                instances = listOf(instanceOf("a"), stopping, instanceOf("c", isReady = false)),
                now = now,
                policy = policy,
                isPanicking = false,
            )
            next.map { endpoint -> endpoint.instance } shouldBe listOf("a")
            next.single().conditions.serving shouldBe true
        }

        test("count a lost instance as lost now when the clock was set back since") {
            val next = Dampening.next(
                previous = listOf(known("a", staleSince = now + 60.minutes)),
                instances = emptyList(),
                now = now,
                policy = policy,
                isPanicking = false,
            )
            next.single().conditions.staleSince shouldBe now.toEpochMilliseconds()
        }

        test("keep a lost instance as stale and drop it once the retention passed, at most half of them at once") {
            val lostLong = now - 3.minutes
            val previous = listOf(known("a", lostLong), known("b", lostLong), known("c", lostLong), known("d"))
            val next = Dampening.next(
                previous = previous,
                instances = emptyList(),
                now = now,
                policy = policy,
                isPanicking = false,
            )
            next.map { endpoint -> endpoint.instance } shouldBe listOf("c", "d")
            next.first { endpoint -> endpoint.instance == "d" }.conditions.staleSince shouldBe now.toEpochMilliseconds()
            next.all { endpoint -> endpoint.conditions.stale } shouldBe true
        }

        test("lose the last lost instance too once the retention passed") {
            val next = Dampening.next(
                previous = listOf(known("a", now - 3.minutes)),
                instances = emptyList(),
                now = now,
                policy = policy,
                isPanicking = false,
            )
            next shouldBe emptyList()
        }

        test("keep every lost instance while the controller panics") {
            val lostLong = now - 3.minutes
            val previous = listOf(known("a", lostLong), known("b", lostLong))
            val kept = Dampening.next(
                previous = previous,
                instances = emptyList(),
                now = now,
                policy = policy,
                isPanicking = true,
            )
            kept.size shouldBe 2
        }
    }

    context("a panic") {
        test("begins when more than half of the ready instances vanish at once") {
            Dampening.isPanic(previousReady = 10, ready = 4, policy = policy) shouldBe true
            Dampening.isPanic(previousReady = 10, ready = 5, policy = policy) shouldBe false
            Dampening.isPanic(previousReady = 0, ready = 0, policy = policy) shouldBe false
        }
    }
})
