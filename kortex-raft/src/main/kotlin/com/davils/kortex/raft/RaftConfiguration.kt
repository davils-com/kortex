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

import com.davils.kore.core.validation.Validatable
import com.davils.kore.core.validation.ValidationScope
import kotlin.time.Duration

/**
 * How a node runs, as [RaftBuilder] describes it.
 *
 * @property members the members when the storage holds nothing, or [Membership.EMPTY] to join a group.
 * @property storage where the member keeps its state.
 * @property tick the length of a tick.
 * @property electionTicks the ticks without a leader before a follower campaigns.
 * @property heartbeatTicks the ticks between the heartbeats of a leader.
 * @property snapshotEvery the applied entries after which the node compacts its log into a snapshot.
 * @property inboxCapacity the most messages and calls waiting for the node; further messages are dropped.
 * @since 1.0.0
 */
public class RaftConfiguration internal constructor(
    private val node: NodeId?,
    public val members: Membership,
    public val storage: RaftStorage,
    private val sender: RaftTransport?,
    private val stateMachine: StateMachine?,
    public val tick: Duration,
    public val electionTicks: Int,
    public val heartbeatTicks: Int,
    public val snapshotEvery: Long,
    public val inboxCapacity: Int,
) : Validatable {
    /**
     * The identity of the member.
     *
     * @since 1.0.0
     */
    public val id: NodeId get() = checkNotNull(node) { MISSING_MESSAGE }

    /**
     * How the member sends its messages.
     *
     * @since 1.0.0
     */
    public val transport: RaftTransport get() = checkNotNull(sender) { MISSING_MESSAGE }

    /**
     * The state the group replicates.
     *
     * @since 1.0.0
     */
    public val machine: StateMachine get() = checkNotNull(stateMachine) { MISSING_MESSAGE }

    override fun ValidationScope.validate() {
        if (node == null) fail(::id, "must name the member", ViolationCodes.MISSING)
        if (sender == null) fail(::transport, "must send the messages", ViolationCodes.MISSING)
        if (stateMachine == null) fail(::machine, "must hold the state", ViolationCodes.MISSING)
        val isTickFitting = tick >= RaftBuilder.MIN_TICK && tick <= RaftBuilder.MAX_TICK
        if (!isTickFitting) fail(::tick, RANGE, ViolationCodes.OUT_OF_RANGE)
        if (electionTicks !in 2..RaftBuilder.MAX_ELECTION_TICKS) {
            fail(
                ::electionTicks,
                RANGE,
                ViolationCodes.OUT_OF_RANGE,
            )
        }
        if (heartbeatTicks !in 1 until electionTicks) fail(::heartbeatTicks, RANGE, ViolationCodes.OUT_OF_RANGE)
        if (snapshotEvery !in 1L..RaftBuilder.MAX_SNAPSHOT_EVERY) {
            fail(
                ::snapshotEvery,
                RANGE,
                ViolationCodes.OUT_OF_RANGE,
            )
        }
        if (inboxCapacity !in 1..RaftBuilder.MAX_INBOX) fail(::inboxCapacity, RANGE, ViolationCodes.OUT_OF_RANGE)
    }

    override fun toString(): String = "RaftConfiguration(${node?.value ?: 0L}, $members, tick=$tick)"

    private companion object {
        private const val RANGE: String = "is out of its range"
        private const val MISSING_MESSAGE: String = "Only a valid configuration is handed out"
    }
}
