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

import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAcknowledgement
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStaging
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

private const val NAME: String = "orders-clients"
private const val FIRST: String = "a-first"
private const val SECOND: String = "b-second"
private const val STEP: Int = 5_000
private const val INTERVAL_MILLIS: Long = 10_000L
private const val START: Long = 1_800_000_000_000L
private const val DEFAULT_MILLIS: Long = 60_000L

private val before: Map<String, JsonElement> = mapOf("ejectionFailures" to JsonPrimitive(3))
private val after: Map<String, JsonElement> = mapOf("ejectionFailures" to JsonPrimitive(5))

private fun configOf(staging: ControlPlaneStaging? = ControlPlaneStaging(steps = listOf(STEP), intervalSeconds = 10)) =
    ControlPlaneConfig(
        metadata = ControlPlaneMetadata(name = NAME),
        service = ORDERS,
        section = "clients",
        patch = after,
        staged = staging,
    )

private fun signalsOf(generation: Long, isApplied: Boolean): ControlPlaneSignals = ControlPlaneSignals(
    requests = 0L,
    errors = 0L,
    applied = listOf(ControlPlaneAcknowledgement(config = NAME, generation = generation, applied = isApplied)),
)

class StagesTest : FunSpec({
    context("a staged config") {
        test("starts at its first generation and keeps the patch the service had as its stable one") {
            val plain = configOf(staging = null).copy(patch = before)
            val first = stagedOf(body = configOf(), stored = plain)
            first.status?.generation shouldBe 1L
            first.status?.stable shouldBe before
            effectiveOf(first) shouldBe before
            val second = stagedOf(body = configOf(), stored = first)
            second.status?.generation shouldBe 2L
            second.status?.stable shouldBe before
            stagedOf(body = configOf(), stored = null).status?.stable.shouldBeNull()
            stagedOf(body = configOf(staging = null), stored = first).status.shouldBeNull()
            effectiveOf(plain) shouldBe before
            isProgressing(plain) shouldBe false
            nextOf(config = plain, ready = listOf(FIRST), acknowledged = emptyMap(), now = START).shouldBeNull()
            isCovered(plain, FIRST) shouldBe true
        }

        test("picks a canary, waits for its interval and every covered instance, and is promoted after its steps") {
            val ready = listOf(SECOND, FIRST)
            val started = stagedOf(body = configOf(), stored = null)
            nextOf(config = started, ready = emptyList(), acknowledged = emptyMap(), now = START).shouldBeNull()
            val canaried = started.copy(
                status = nextOf(config = started, ready = ready, acknowledged = emptyMap(), now = START),
            )
            canaried.status?.canary shouldBe FIRST
            isCovered(canaried, FIRST) shouldBe true
            val canaryApplied = mapOf(FIRST to signalsOf(generation = 1L, isApplied = true))
            nextOf(config = canaried, ready = ready, acknowledged = canaryApplied, now = START + 1L).shouldBeNull()
            val stepped = canaried.copy(
                status = nextOf(
                    config = canaried,
                    ready = ready,
                    acknowledged = canaryApplied,
                    now = START + INTERVAL_MILLIS,
                ),
            )
            stepped.status?.step shouldBe 1
            stepped.status?.basisPoints shouldBe STEP
            val allApplied = canaryApplied + (SECOND to signalsOf(generation = 1L, isApplied = true))
            val promoted = nextOf(
                config = stepped,
                ready = ready,
                acknowledged = allApplied,
                now = START + 2 * INTERVAL_MILLIS,
            )
            promoted?.phase shouldBe ControlPlaneStagingStatusPhase.PROMOTED
            val done = stepped.copy(status = promoted)
            isProgressing(done) shouldBe false
            effectiveOf(done) shouldBe after
            nextOf(config = done, ready = ready, acknowledged = allApplied, now = START).shouldBeNull()
        }

        test("falls back as soon as one instance refuses the patch and ignores other generations and configs") {
            val ready = listOf(FIRST, SECOND)
            val started = stagedOf(body = configOf(), stored = null)
            val config = started.copy(status = started.status?.copy(canary = FIRST, since = START))
            val stale = mapOf(FIRST to signalsOf(generation = 7L, isApplied = false))
            nextOf(config = config, ready = ready, acknowledged = stale, now = START).shouldBeNull()
            val refused = mapOf(SECOND to signalsOf(generation = 1L, isApplied = false))
            val status = nextOf(config = config, ready = ready, acknowledged = refused, now = START)
            status?.phase shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
            effectiveOf(config.copy(status = status)).shouldBeNull()
            isCovered(configOf(staging = null), SECOND) shouldBe true
            val quiet = mapOf(FIRST to ControlPlaneSignals(requests = 0L, errors = 0L))
            val undated = config.copy(status = config.status?.copy(since = null))
            nextOf(config = undated, ready = ready, acknowledged = quiet, now = START).shouldBeNull()
            nextOf(config = config, ready = emptyList(), acknowledged = quiet, now = START).shouldBeNull()
            val bare = config.copy(
                staged = null,
                status = config.status?.copy(step = 0, since = START - DEFAULT_MILLIS),
            )
            nextOf(config = bare, ready = ready, acknowledged = mapOf(FIRST to signalsOf(1L, true)), now = START)
                ?.phase shouldBe ControlPlaneStagingStatusPhase.PROMOTED
        }
    }
})
