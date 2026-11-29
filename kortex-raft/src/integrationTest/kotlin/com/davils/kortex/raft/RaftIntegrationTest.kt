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

package com.davils.kortex.raft

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.fixture.raft.KvMachine
import com.davils.kortex.raft.fixture.Ensemble
import com.davils.kortex.raft.fixture.IpcWiring
import com.davils.kortex.raft.fixture.Member
import com.davils.kortex.raft.fixture.MeshWiring
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBePositive
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val KEY: String = "region"
private const val VALUE: String = "eu-central"
private const val WRITES: Int = 5
private const val SPEC_TIMEOUT: Long = 90_000L

private val patience: Duration = 30.seconds
private val quiet: Duration = 2.seconds
private val names: List<String> = listOf("store-1", "store-2", "store-3")

private suspend fun Member.replicated(): String? {
    node.read().failureOrNull() shouldBe null
    return machine.valueOf(KEY)
}

private suspend fun Ensemble.replicates() {
    withMembers { started ->
        val leader = withTimeout(patience) { leaderOf(started) }
        leader.node.propose(KvMachine.commandOf(KEY, VALUE)).failureOrNull() shouldBe null
        started.filter { member -> member != leader }.forEach { follower -> follower.replicated() shouldBe VALUE }
    }
}

class RaftIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a group of services on the mesh") {
        test("elects a leader, replicates a command over mutual TLS and reads it on every follower") {
            Ensemble(wiring = MeshWiring.of(names), members = names).replicates()
        }

        test("brings a member that joins late up to date with a snapshot") {
            val group = Ensemble(wiring = MeshWiring.of(names), members = names, snapshotEvery = 1L)
            group.withMembers(names.take(2)) { started ->
                val leader = withTimeout(patience) { group.leaderOf(started) }
                repeat(WRITES) { leader.node.propose(KvMachine.commandOf(KEY, VALUE)) }
                group.withMember(names.last()) { late ->
                    withTimeout(patience) { late.node.status.first { status -> status.applied.value >= WRITES } }
                    late.machine.valueOf(KEY) shouldBe VALUE
                    late.machine.restores.shouldBePositive()
                }
            }
        }

        test("drops what a peer sends unless it calls as the principal it is configured with") {
            val pair = names.take(2)
            val group = Ensemble(wiring = MeshWiring.of(names, forged = pair.first() to pair.last()), members = pair)
            group.withMembers(pair) { started ->
                withTimeoutOrNull(quiet) { group.leaderOf(started) } shouldBe null
            }
        }
    }

    context("a group of services on the same host") {
        test("elects a leader and replicates a command over IPC") {
            Ensemble(wiring = IpcWiring(names), members = names).replicates()
        }
    }
})
