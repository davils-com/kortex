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
import io.kotest.matchers.string.shouldNotContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val PRINCIPAL: String = "spiffe://kortex.test/service/store-2"
private const val VIA: String = "store-2"

private val own: NodeId = NodeId(1L)
private val other: NodeId = NodeId(2L)

private fun RaftGroupBuilder.member() {
    node {
        id = own
        machine = Recording()
    }
}

private fun refusalsOf(configure: RaftGroupBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = RaftGroupBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class RaftGroupConfigurationTest : FunSpec({
    context("a group") {
        test("reports what its member lacks under node and leaves its state machine to a plugin") {
            refusalsOf { } shouldBe listOf("node.id" to ViolationCodes.MISSING)
        }

        test("refuses every size and duration out of its range, at the limit and one past it") {
            refusalsOf {
                member()
                batchBytes = RaftGroupBuilder.MAX_BATCH_BYTES
                chunkBytes = RaftGroupBuilder.MAX_CHUNK_BYTES
                outbox = RaftBuilder.MAX_INBOX
                timeout = RaftGroupBuilder.MAX_TIMEOUT
            } shouldBe emptyList()
            val past = refusalsOf {
                member()
                batchBytes = RaftGroupBuilder.MAX_BATCH_BYTES + 1L
                chunkBytes = RaftGroupBuilder.MAX_CHUNK_BYTES + 1
                outbox = RaftBuilder.MAX_INBOX + 1
                timeout = RaftGroupBuilder.MAX_TIMEOUT + 1.milliseconds
            }
            val none = refusalsOf {
                member()
                batchBytes = 0L
                chunkBytes = 0
                outbox = 0
                timeout = Duration.ZERO
            }
            val expected = listOf(
                "batchBytes",
                "chunkBytes",
                "outbox",
                "timeout",
            ).map { path -> path to ViolationCodes.OUT_OF_RANGE }
            past shouldContainExactlyInAnyOrder expected
            none shouldContainExactlyInAnyOrder expected
        }

        test("refuses a peer without a principal or a target, a peer named twice and the member as its own peer") {
            val refusals = refusalsOf {
                member()
                peer(other, principal = " ", via = "")
                peer(other, principal = PRINCIPAL, via = VIA)
                peer(own, principal = PRINCIPAL, via = VIA)
            }
            refusals.map { refusal -> refusal.second } shouldContainExactlyInAnyOrder listOf(
                ViolationCodes.MISSING,
                ViolationCodes.MISSING,
                ViolationCode.DUPLICATE,
                ViolationCodes.SELF,
            )
        }

        test("hands out its peers, never their principals in its text, and refuses every change once evaluated") {
            val builder = RaftGroupBuilder()
            builder.member()
            builder.peer(other, principal = PRINCIPAL, via = VIA)
            val configuration = builder.build()
            val peer = configuration.peers.getValue(other.value)
            listOf(peer.node, peer.principal, peer.via) shouldBe listOf(other, PRINCIPAL, VIA)
            configuration.timeout shouldBe RaftGroupBuilder.DEFAULT_TIMEOUT
            configuration.toString() shouldNotContain PRINCIPAL
            peer.toString() shouldContain VIA
            shouldThrow<IllegalStateException> { builder.timeout = Duration.ZERO }
            shouldThrow<IllegalStateException> { builder.node { } }
            shouldThrow<IllegalStateException> { builder.peer(other, principal = PRINCIPAL, via = VIA) }
        }
    }
})
