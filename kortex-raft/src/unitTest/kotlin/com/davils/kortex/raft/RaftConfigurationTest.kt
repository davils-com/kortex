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

import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.raft.fixture.Recording
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private const val OVER_LIMITS: Int = 4

private fun refusalsOf(configure: RaftBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = RaftBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class RaftConfigurationTest : FunSpec({
    context("a description") {
        test("needs an identity, a transport and a state machine") {
            refusalsOf { } shouldContainExactlyInAnyOrder listOf(
                "id" to ViolationCodes.MISSING,
                "transport" to ViolationCodes.MISSING,
                "machine" to ViolationCodes.MISSING,
            )
        }

        test("refuses every number out of its range") {
            refusalsOf {
                id = NodeId(1L)
                transport = RaftTransport { }
                machine = Recording()
                tick = 0.milliseconds
                electionTicks = 1
                heartbeatTicks = 1
                snapshotEvery = 0L
                inboxCapacity = 0
            }.map { refusal -> refusal.first } shouldContainExactlyInAnyOrder
                listOf("tick", "electionTicks", "heartbeatTicks", "snapshotEvery", "inboxCapacity")
            refusalsOf {
                id = NodeId(1L)
                transport = RaftTransport { }
                machine = Recording()
                tick = 1.minutes
                electionTicks = RaftBuilder.MAX_ELECTION_TICKS + 1
                snapshotEvery = RaftBuilder.MAX_SNAPSHOT_EVERY + 1
                inboxCapacity = RaftBuilder.MAX_INBOX + 1
            }.size shouldBe OVER_LIMITS
        }

        test("needs a heartbeat of at least one tick") {
            refusalsOf {
                id = NodeId(1L)
                transport = RaftTransport { }
                machine = Recording()
                heartbeatTicks = 0
            } shouldBe listOf("heartbeatTicks" to ViolationCodes.OUT_OF_RANGE)
        }

        test("hands out what it describes and refuses every change once evaluated") {
            val builder = RaftBuilder()
            builder.id = NodeId(1L)
            builder.transport = RaftTransport { }
            builder.machine = Recording()
            builder.members = Membership(setOf(NodeId(1L)))
            builder.storage = memoryStorage()
            val configuration = builder.build()
            configuration.id shouldBe NodeId(1L)
            configuration.tick shouldBe RaftBuilder.DEFAULT_TICK
            configuration.toString() shouldContain "RaftConfiguration(1"
            builder.id shouldBe NodeId(1L)
            shouldThrow<IllegalStateException> { builder.id = null }
            shouldThrow<IllegalStateException> { builder.members = Membership.EMPTY }
            shouldThrow<IllegalStateException> { builder.storage = memoryStorage() }
            shouldThrow<IllegalStateException> { builder.transport = null }
            shouldThrow<IllegalStateException> { builder.machine = null }
            shouldThrow<IllegalStateException> { builder.tick = RaftBuilder.MIN_TICK }
            shouldThrow<IllegalStateException> { builder.electionTicks = 2 }
            shouldThrow<IllegalStateException> { builder.heartbeatTicks = 1 }
            shouldThrow<IllegalStateException> { builder.snapshotEvery = 1L }
            shouldThrow<IllegalStateException> { builder.inboxCapacity = 1 }
        }
    }
})
