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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.raft.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.fixture.raft.Cluster
import com.davils.kortex.fixture.raft.SplitMix
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.RaftFailure
import com.davils.kortex.raft.core.Forward
import com.davils.kortex.raft.core.RaftCore
import com.davils.kortex.raft.core.Refusal
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val THREE: Int = 3
private const val APPLIED: Long = 10L
private const val LATER: Long = 12L

private fun proposal(): Event.Propose = Event.Propose(Payload.Command("c".encodeToByteString()), CompletableDeferred())

private fun Forwards.forwarded(core: RaftCore, event: Event.Propose): ByteString {
    forward(core = core, event = event, refusal = Refusal.NotLeader)
    val outgoing = core.ready().messages
    val sent = outgoing.filterIsInstance<Message.Propose>()
    core.advance(core.ready())
    return sent.last().context
}

private suspend fun failureOf(event: Event.Propose): RaftFailure? {
    val done = event.done.takeIf { found -> found.isCompleted } ?: return null
    return done.await().failureOrNull()
}

class ForwardsTest : FunSpec({
    context("the commands a follower forwards") {
        test("wait for the answer of the leader, fail when it never comes and end with the member") {
            val cluster = Cluster(size = THREE)
            val leader = cluster.awaitLeader()
            val follower = cluster.ids.first { id -> id != leader.id }
            val core = cluster.node(follower).core
            val forwards = Forwards(entropy = SplitMix(1L), expiry = 1)
            val term = leader.core.term
            val proposals = hashMapOf<Long, Pending>()
            val late = proposal()
            val lateContext = forwards.forwarded(core, late)
            forwards.taken(
                Forward(context = lateContext, index = LogIndex(APPLIED - 1), term = term, isRejected = false),
                applied = APPLIED,
                proposals = proposals,
            )
            failureOf(late) shouldBe RaftFailure.Indeterminate
            val replaced = Pending(term = 0L, command = CompletableDeferred(), change = null)
            proposals[LATER] = replaced
            val taken = proposal()
            val takenContext = forwards.forwarded(core, taken)
            forwards.taken(
                Forward(context = takenContext, index = LogIndex(LATER), term = term, isRejected = false),
                applied = APPLIED,
                proposals = proposals,
            )
            replaced.command?.isCompleted shouldBe true
            proposals.getValue(LATER).term shouldBe term.value
            forwards.taken(
                Forward(context = takenContext, index = LogIndex(LATER), term = term, isRejected = false),
                applied = APPLIED,
                proposals = proposals,
            )
            val rejected = proposal()
            val rejectedContext = forwards.forwarded(core, rejected)
            forwards.taken(
                Forward(context = rejectedContext, index = LogIndex.ZERO, term = term, isRejected = true),
                applied = APPLIED,
                proposals = proposals,
            )
            failureOf(rejected) shouldBe RaftFailure.Dropped
            val unanswered = proposal()
            forwards.forwarded(core, unanswered)
            repeat(2) { forwards.tick() }
            failureOf(unanswered) shouldBe RaftFailure.Indeterminate
            val ended = proposal()
            forwards.forwarded(core, ended)
            forwards.failAll(RaftFailure.Stopped)
            failureOf(ended) shouldBe RaftFailure.Stopped
            val large = proposal()
            forwards.forward(core = core, event = large, refusal = Refusal.TooLarge)
            failureOf(large) shouldBe RaftFailure.TooLarge
        }
    }
})
