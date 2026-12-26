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
import com.davils.kortex.controlplane.internal.staged.fixture.VIEWED_AT
import com.davils.kortex.controlplane.internal.staged.fixture.viewOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneAcknowledgement
import com.davils.kortex.network.api.controlplane.model.ControlPlaneConfig
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneSignals
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStaging
import com.davils.kortex.network.api.controlplane.model.ControlPlaneStagingStatusPhase
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val NAME: String = "orders-clients"
private const val FIRST: String = "a-first"
private const val SECOND: String = "b-second"
private const val STEP: Int = 5_000
private const val ALL: Int = 10_000
private const val REVISION: Long = 41L

private val INTERVAL = 10.seconds
private val DEFAULT_INTERVAL = 1.minutes
private val LONG = 1.hours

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

private fun canariedOf(share: Int): ControlPlaneConfig {
    val started = stagedOf(body = configOf(), stored = null, revision = 0L)
    val step = 1.takeIf { share > 0 } ?: 0
    return started.copy(status = started.status?.copy(canary = FIRST, step = step, basisPoints = share))
}

class StagesTest : FunSpec({
    context("a staged config") {
        test("starts at a generation above every earlier one and keeps the patch the service had as its stable one") {
            val plain = configOf(staging = null).copy(patch = before)
            val first = stagedOf(body = configOf(), stored = plain, revision = 0L)
            first.status?.generation shouldBe 1L
            first.status?.stable shouldBe before
            effectiveOf(first) shouldBe before
            val second = stagedOf(body = configOf(), stored = first, revision = 0L)
            second.status?.generation shouldBe 2L
            second.status?.stable shouldBe before
            val anew = stagedOf(body = configOf(), stored = null, revision = REVISION)
            anew.status?.generation shouldBe REVISION + 1L
            anew.status?.stable.shouldBeNull()
            stagedOf(body = configOf(staging = null), stored = first, revision = REVISION).status.shouldBeNull()
            effectiveOf(plain) shouldBe before
            isProgressing(plain) shouldBe false
            nextOf(plain, viewOf(ready = listOf(FIRST))).shouldBeNull()
            isCovered(plain, FIRST) shouldBe true
        }

        test("covers every instance without a share and holds a step for a minute without an interval") {
            val config = canariedOf(share = 0)
            isCovered(config, SECOND) shouldBe false
            isCovered(config.copy(status = config.status?.copy(basisPoints = null)), SECOND) shouldBe true
            intervalOf(configOf()) shouldBe INTERVAL
            intervalOf(configOf(ControlPlaneStaging(steps = listOf(STEP)))) shouldBe DEFAULT_INTERVAL
        }

        test("picks a canary, waits for its interval and every covered instance, and is promoted after its steps") {
            val ready = listOf(SECOND, FIRST)
            val started = stagedOf(body = configOf(), stored = null, revision = 0L)
            nextOf(started, viewOf(ready = emptyList())).shouldBeNull()
            val canaried = started.copy(status = nextOf(started, viewOf(ready = ready)))
            canaried.status?.canary shouldBe FIRST
            isCovered(canaried, FIRST) shouldBe true
            val canaryApplied = mapOf(FIRST to signalsOf(generation = 1L, isApplied = true))
            nextOf(canaried, viewOf(ready = ready, acknowledged = canaryApplied, held = 1.seconds)).shouldBeNull()
            val due = viewOf(ready = ready, acknowledged = canaryApplied, held = INTERVAL)
            val stepped = canaried.copy(status = nextOf(canaried, due))
            stepped.status?.step shouldBe 1
            stepped.status?.basisPoints shouldBe STEP
            val allApplied = canaryApplied + (SECOND to signalsOf(generation = 1L, isApplied = true))
            val whole = viewOf(ready = ready, acknowledged = allApplied, held = INTERVAL)
            val promoted = nextOf(stepped, whole)
            promoted?.phase shouldBe ControlPlaneStagingStatusPhase.PROMOTED
            promoted?.since shouldBe VIEWED_AT
            val done = stepped.copy(status = promoted)
            isProgressing(done) shouldBe false
            effectiveOf(done) shouldBe after
            nextOf(done, whole).shouldBeNull()
        }

        test("moves on only with the word of its canary and of every instance it covers") {
            val config = canariedOf(share = ALL)
            val both = listOf(FIRST, SECOND)
            val applied = both.associateWith { signalsOf(generation = 1L, isApplied = true) }
            val held = mapOf(
                "without any instance" to viewOf(ready = emptyList(), acknowledged = applied, held = LONG),
                "without its canary" to viewOf(ready = listOf(SECOND), acknowledged = applied, held = LONG),
                "without a word" to viewOf(ready = both, held = LONG),
                "while one is not ready" to
                    viewOf(ready = listOf(FIRST), known = both, acknowledged = applied, held = LONG),
                "while one fails" to
                    viewOf(ready = both, acknowledged = applied, held = LONG, failing = 1.seconds),
            )
            held.forEach { (reason, view) -> withClue(reason) { nextOf(config, view).shouldBeNull() } }
            val next = nextOf(config, viewOf(ready = both, acknowledged = applied, held = LONG))
            next?.phase shouldBe ControlPlaneStagingStatusPhase.PROMOTED
        }

        test("falls back once an instance it reached fails for longer than its grace") {
            val next = nextOf(canariedOf(share = 0), viewOf(ready = listOf(SECOND), failing = 30.seconds))
            next?.phase shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
        }

        test("falls back as soon as one instance refuses the patch and ignores other generations and configs") {
            val ready = listOf(FIRST, SECOND)
            val config = canariedOf(share = 0)
            val stale = mapOf(FIRST to signalsOf(generation = 7L, isApplied = false))
            nextOf(config, viewOf(ready = ready, acknowledged = stale)).shouldBeNull()
            val refused = mapOf(SECOND to signalsOf(generation = 1L, isApplied = false))
            val status = nextOf(config, viewOf(ready = ready, acknowledged = refused))
            status?.phase shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
            effectiveOf(config.copy(status = status)).shouldBeNull()
            isCovered(configOf(staging = null), SECOND) shouldBe true
            val quiet = mapOf(FIRST to ControlPlaneSignals(requests = 0L, errors = 0L))
            nextOf(config, viewOf(ready = ready, acknowledged = quiet, held = LONG)).shouldBeNull()
            val bare = config.copy(staged = null)
            val applied = mapOf(FIRST to signalsOf(generation = 1L, isApplied = true))
            val promoted = nextOf(bare, viewOf(ready = ready, acknowledged = applied, held = DEFAULT_INTERVAL))
            promoted?.phase shouldBe ControlPlaneStagingStatusPhase.PROMOTED
        }
    }
})
