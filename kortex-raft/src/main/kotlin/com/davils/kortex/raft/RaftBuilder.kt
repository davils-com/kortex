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

import com.davils.kore.core.annotation.DavilsDsl
import com.davils.kore.core.dsl.ValidatingBuilder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Describes a node of a Raft group.
 *
 * Not thread-safe: a builder is filled by one caller and sealed by its evaluation, after which every setter throws.
 *
 * @since 1.0.0
 */
@DavilsDsl
public class RaftBuilder internal constructor() : ValidatingBuilder<RaftConfiguration>() {
    override val subject: String get() = "raft"

    /**
     * The identity of the member; required. A member that restarts with storage that kept nothing needs a new one.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var id: NodeId? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The members when the storage holds nothing, the same for every member of a new group; [Membership.EMPTY] by
     * default, for a member that joins as a learner and learns its group from the leader.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var members: Membership = Membership.EMPTY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * Where the member keeps its state; [memoryStorage] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var storage: RaftStorage = memoryStorage()
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * How the member sends its messages; required.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var transport: RaftTransport? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The state the group replicates; required.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var machine: StateMachine? = null
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The length of a tick, between [MIN_TICK] and [MAX_TICK]; [DEFAULT_TICK] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var tick: Duration = DEFAULT_TICK
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The ticks without a leader before a follower campaigns, drawn anew between this and twice this; between 2 and
     * [MAX_ELECTION_TICKS], 10 by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var electionTicks: Int = DEFAULT_ELECTION_TICKS
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The ticks between the heartbeats of a leader, fewer than the election ticks; 1 by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var heartbeatTicks: Int = 1
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The applied entries after which the node compacts its log into a snapshot, between 1 and [MAX_SNAPSHOT_EVERY];
     * [DEFAULT_SNAPSHOT_EVERY] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var snapshotEvery: Long = DEFAULT_SNAPSHOT_EVERY
        set(value) {
            checkOpen()
            field = value
        }

    /**
     * The most messages and calls waiting for the node, between 1 and [MAX_INBOX]; [DEFAULT_INBOX] by default.
     *
     * @throws IllegalStateException when the builder was already evaluated.
     * @since 1.0.0
     */
    public var inboxCapacity: Int = DEFAULT_INBOX
        set(value) {
            checkOpen()
            field = value
        }

    override fun assemble(): RaftConfiguration = RaftConfiguration(
        node = id,
        members = members,
        storage = storage,
        sender = transport,
        stateMachine = machine,
        tick = tick,
        electionTicks = electionTicks,
        heartbeatTicks = heartbeatTicks,
        snapshotEvery = snapshotEvery,
        inboxCapacity = inboxCapacity,
    )

    /**
     * The defaults and limits of a node.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * The tick unless another is set.
         *
         * @since 1.0.0
         */
        public val DEFAULT_TICK: Duration = 100.milliseconds

        /**
         * The shortest tick.
         *
         * @since 1.0.0
         */
        public val MIN_TICK: Duration = 1.milliseconds

        /**
         * The longest tick.
         *
         * @since 1.0.0
         */
        public val MAX_TICK: Duration = 10.seconds

        /**
         * The election ticks unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_ELECTION_TICKS: Int = 10

        /**
         * The most election ticks.
         *
         * @since 1.0.0
         */
        public const val MAX_ELECTION_TICKS: Int = 1_000

        /**
         * The entries between snapshots unless another number is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_SNAPSHOT_EVERY: Long = 10_000L

        /**
         * The most entries between snapshots.
         *
         * @since 1.0.0
         */
        public const val MAX_SNAPSHOT_EVERY: Long = 10_000_000L

        /**
         * The inbox unless another is set.
         *
         * @since 1.0.0
         */
        public const val DEFAULT_INBOX: Int = 1_024

        /**
         * The largest inbox.
         *
         * @since 1.0.0
         */
        public const val MAX_INBOX: Int = 65_536
    }
}
