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

import com.davils.kortex.controlplane.api.model.ControlPlaneAcknowledgement
import com.davils.kortex.controlplane.api.model.ControlPlaneConfig
import com.davils.kortex.controlplane.api.model.ControlPlaneMetadata
import com.davils.kortex.controlplane.api.model.ControlPlaneSignals
import com.davils.kortex.controlplane.api.model.ControlPlaneStaging
import com.davils.kortex.controlplane.api.model.ControlPlaneStagingStatusPhase
import com.davils.kortex.controlplane.fixture.ORDERS
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import kotlinx.serialization.json.JsonPrimitive

private const val NAME: String = "orders-clients"
private const val INSTANCES: Int = 8
private const val QUARTER: Int = 2_500
private const val HALF: Int = 5_000
private const val ALL: Int = 10_000
private const val INTERVAL_SECONDS: Int = 10
private const val MILLIS: Long = 1_000L
private const val START: Long = 1_800_000_000_000L
private const val MOST_ROUNDS: Int = 20

private const val STORMED: Int = 32
private const val MOST_ACKNOWLEDGEMENTS: Int = 64

private val ready: List<String> = List(INSTANCES) { index -> "instance-$index" }

private val invalid: ControlPlaneConfig = ControlPlaneConfig(
    metadata = ControlPlaneMetadata(name = NAME),
    service = ORDERS,
    section = "clients",
    patch = mapOf("ejectionFailures" to JsonPrimitive(-1)),
    staged = ControlPlaneStaging(steps = listOf(QUARTER, HALF, ALL), intervalSeconds = INTERVAL_SECONDS),
)

private fun refusedBy(instances: Collection<String>, generation: Long): Map<String, ControlPlaneSignals> =
    instances.associateWith { _ ->
        ControlPlaneSignals(
            requests = 0L,
            errors = 0L,
            applied = listOf(ControlPlaneAcknowledgement(config = NAME, generation = generation, applied = false)),
        )
    }

private fun stormOf(configs: List<ControlPlaneConfig>): Map<String, ControlPlaneSignals> {
    val refusals = configs.map { config ->
        ControlPlaneAcknowledgement(
            config = config.metadata.name,
            generation = config.status?.generation ?: 0L,
            applied = false,
        )
    }
    val ghosts = List(MOST_ACKNOWLEDGEMENTS - configs.size) { index ->
        ControlPlaneAcknowledgement(config = "ghost-$index", generation = index.toLong(), applied = false)
    }
    val signals = ControlPlaneSignals(requests = 0L, errors = 0L, applied = refusals + ghosts)
    return ready.associateWith { _ -> signals }
}

class StagedAcceptanceTest : FunSpec({
    context("a staged config that every instance refuses") {
        test("reaches the canary alone and falls back before any other instance applies it") {
            var config = stagedOf(body = invalid, stored = null)
            val reached = mutableSetOf<String>()
            var round = 0
            while (isProgressing(config) && round < MOST_ROUNDS) {
                val covered = ready.filter { instance -> config.status?.canary != null && isCovered(config, instance) }
                reached += covered
                val generation = config.status?.generation ?: 0L
                val acknowledged = refusedBy(instances = covered, generation = generation)
                val now = START + round * INTERVAL_SECONDS * MILLIS
                val next = nextOf(config = config, ready = ready, acknowledged = acknowledged, now = now)
                config = config.copy(status = next ?: config.status)
                round += 1
            }
            config.status?.phase shouldBe ControlPlaneStagingStatusPhase.ROLLED_BACK
            reached.size shouldBeLessThanOrEqual 1
            effectiveOf(config) shouldBe null
        }
    }

    context("a storm of refusals for many staged configs at once") {
        test("falls back from every config while none of them reaches more than its canary") {
            var configs = List(STORMED) { index ->
                val body = invalid.copy(metadata = ControlPlaneMetadata(name = "$NAME-$index"))
                stagedOf(body = body, stored = null)
            }
            val reached = configs.associate { config -> config.metadata.name to mutableSetOf<String>() }
            var round = 0
            while (configs.any(::isProgressing) && round < MOST_ROUNDS) {
                val acknowledged = stormOf(configs)
                val now = START + round * INTERVAL_SECONDS * MILLIS
                configs = configs.map { config ->
                    val covered = ready.filter { instance -> isCovered(config, instance) }
                    reached.getValue(config.metadata.name) += covered
                    val next = nextOf(config = config, ready = ready, acknowledged = acknowledged, now = now)
                    config.copy(status = next ?: config.status)
                }
                round += 1
            }
            configs.map { config -> config.status?.phase }.toSet() shouldBe
                setOf(ControlPlaneStagingStatusPhase.ROLLED_BACK)
            reached.values.maxOf { instances -> instances.size } shouldBeLessThanOrEqual 1
        }
    }
})
