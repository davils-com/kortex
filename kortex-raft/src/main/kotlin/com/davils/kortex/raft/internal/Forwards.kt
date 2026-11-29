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
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.random.Entropy
import com.davils.kortex.raft.RaftFailure
import com.davils.kortex.raft.core.Forward
import com.davils.kortex.raft.core.RaftCore
import com.davils.kortex.raft.core.Refusal
import kotlinx.io.bytestring.ByteString

private const val CONTEXT_BYTES: Int = 16

internal class Forwards(private val entropy: Entropy, private val expiry: Int) {
    private val pending: MutableMap<ByteString, PendingForward> = hashMapOf()

    fun forward(core: RaftCore, event: Event.Propose, refusal: Refusal) {
        val context = ByteString(entropy.nextBytes(CONTEXT_BYTES))
        val failure = refusal.takeUnless { found -> found == Refusal.NotLeader } ?: core.forward(context, event.payload)
        if (failure == null) pending[context] = PendingForward(event.done)
        failure?.let { found -> event.done.complete(Outcome.Failure(failureOf(found, core.leader))) }
    }

    fun tick() {
        val unanswered = pending.filterValues { forward ->
            forward.ticks += 1
            forward.ticks > expiry
        }
        unanswered.forEach { (context, forward) ->
            pending.remove(context)
            forward.done.complete(Outcome.Failure(RaftFailure.Indeterminate))
        }
    }

    fun taken(answer: Forward, applied: Long, proposals: MutableMap<Long, Pending>) {
        val forward = pending.remove(answer.context) ?: return
        val index = answer.index.value
        val failure = RaftFailure.Dropped.takeIf { answer.isRejected }
            ?: RaftFailure.Indeterminate.takeIf { index <= applied }
        failure?.let { found -> forward.done.complete(Outcome.Failure(found)) }
        if (failure != null) return
        proposals.remove(index)?.fail(RaftFailure.Dropped)
        proposals[index] = Pending(term = answer.term.value, command = forward.done, change = null)
    }

    fun failAll(failure: RaftFailure) {
        pending.values.forEach { forward -> forward.done.complete(Outcome.Failure(failure)) }
        pending.clear()
    }
}
