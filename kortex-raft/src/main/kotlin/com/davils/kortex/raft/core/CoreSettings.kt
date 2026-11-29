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
import com.davils.kortex.raft.Limits

/**
 * The timing and the limits of a core, in ticks of its driver.
 *
 * @property electionTicks the ticks without a leader before a follower campaigns, drawn anew between this and twice
 * this for every election.
 * @property heartbeatTicks the ticks between the heartbeats of a leader.
 * @property maxInflight the most messages a leader sends to one member before it hears back.
 * @property maxAppendEntries the most entries of one message.
 * @property maxAppendBytes the most bytes of the entries of one message.
 * @throws IllegalArgumentException when a value is out of its range.
 * @since 1.0.0
 */
@DavilsInternal
public class CoreSettings(
    public val electionTicks: Int = DEFAULT_ELECTION_TICKS,
    public val heartbeatTicks: Int = DEFAULT_HEARTBEAT_TICKS,
    public val maxInflight: Int = Limits.MAX_INFLIGHT,
    public val maxAppendEntries: Int = Limits.MAX_APPEND_ENTRIES,
    public val maxAppendBytes: Long = Limits.MAX_APPEND_BYTES,
) {
    init {
        require(heartbeatTicks in 1 until electionTicks) { "A heartbeat comes more often than an election" }
        require(maxInflight in 1..Limits.MAX_INFLIGHT) { "The inflight messages are out of range" }
        require(maxAppendEntries in 1..Limits.MAX_APPEND_ENTRIES) { "The entries of a message are out of range" }
        require(maxAppendBytes in 1L..Limits.MAX_APPEND_BYTES) { "The bytes of a message are out of range" }
    }

    override fun toString(): String = "CoreSettings(election=$electionTicks, heartbeat=$heartbeatTicks)"

    private companion object {
        private const val DEFAULT_ELECTION_TICKS: Int = 10
        private const val DEFAULT_HEARTBEAT_TICKS: Int = 1
    }
}
