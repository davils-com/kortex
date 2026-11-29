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

package com.davils.kortex.raft.core

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Snapshot

internal class Following(private val node: NodeState) {
    private val log: RaftLog get() = node.log

    fun onAppend(message: Message.Append) {
        heard(message.from)
        if (message.prevIndex.value < log.committed) return respond(message.from, log.committed)
        val result = log.maybeAppend(
            prevIndex = message.prevIndex.value,
            prevTerm = message.prevTerm.value,
            commit = message.commit.value,
            incoming = message.entries,
        )
        when (result) {
            is AppendResult.Appended -> respond(message.from, result.last)
            AppendResult.Mismatch -> reject(message)
        }
    }

    fun onHeartbeat(message: Message.Heartbeat) {
        heard(message.from)
        log.commitTo(message.commit.value)
        node.send(
            Message.HeartbeatResponse(
                from = node.id,
                to = message.from,
                term = node.currentTerm,
                context = message.context,
            ),
        )
    }

    fun onSnapshot(message: Message.InstallSnapshot) {
        heard(message.from)
        val index = log.lastIndex.takeIf { restore(message.snapshot) } ?: log.committed
        respond(message.from, index)
    }

    fun onReadIndexResponse(message: Message.ReadIndexResponse) {
        node.readStates += ReadState(context = message.context, index = message.index)
    }

    private fun heard(leader: NodeId) {
        node.electionElapsed = 0
        node.leader = leader
    }

    private fun restore(snapshot: Snapshot): Boolean {
        val index = snapshot.index.value
        if (index <= log.committed) return false
        val isHeld = log.termOf(index) == snapshot.term.value
        if (isHeld) log.commitTo(index)
        if (!isHeld) install(snapshot)
        return !isHeld
    }

    private fun install(snapshot: Snapshot) {
        log.restore(snapshot)
        node.membership = snapshot.membership
        node.snapshot = snapshot
        node.snapshotToApply = snapshot
    }

    private fun respond(to: NodeId, index: Long) {
        node.send(
            Message.AppendResponse(
                from = node.id,
                to = to,
                term = node.currentTerm,
                isRejected = false,
                index = LogIndex(index),
                hint = LogIndex(log.lastIndex),
            ),
        )
    }

    private fun reject(message: Message.Append) {
        node.send(
            Message.AppendResponse(
                from = node.id,
                to = message.from,
                term = node.currentTerm,
                isRejected = true,
                index = message.prevIndex,
                hint = LogIndex(minOf(a = message.prevIndex.value, b = log.lastIndex)),
            ),
        )
    }
}
