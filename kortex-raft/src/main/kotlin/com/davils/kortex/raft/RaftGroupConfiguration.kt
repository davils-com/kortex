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
 * How the plugin [Raft] runs its member, as [RaftGroupBuilder] describes it.
 *
 * @param node the description of the member, as for [raftNode].
 * @property peers the other members, by identity.
 * @property batchBytes the bytes of messages sent to a peer in one call.
 * @property chunkBytes the bytes of a snapshot sent to a peer in one call.
 * @property outbox the most messages waiting for one peer; further ones are dropped, which Raft tolerates.
 * @property timeout how long a call to a peer may take before its messages are dropped.
 * @since 1.0.0
 */
public class RaftGroupConfiguration internal constructor(
    internal val node: RaftBuilder.() -> Unit,
    public val peers: Map<Long, RaftPeer>,
    public val batchBytes: Long,
    public val chunkBytes: Int,
    public val outbox: Int,
    public val timeout: Duration,
) : Validatable {
    override fun ValidationScope.validate() {
        val described = RaftBuilder()
        described.node()
        described.transport = RaftTransport { }
        val errors = described.validate().errors.filterNot { violation -> violation.path.toString() == MACHINE }
        within(::node) { include(errors) }
        val own = described.id
        if (own != null && own.value in peers) fail(::peers, "must not name the member itself", ViolationCodes.SELF)
        if (batchBytes !in 1L..RaftGroupBuilder.MAX_BATCH_BYTES) fail(::batchBytes, RANGE, ViolationCodes.OUT_OF_RANGE)
        if (chunkBytes !in 1..RaftGroupBuilder.MAX_CHUNK_BYTES) fail(::chunkBytes, RANGE, ViolationCodes.OUT_OF_RANGE)
        if (outbox !in 1..RaftBuilder.MAX_INBOX) fail(::outbox, RANGE, ViolationCodes.OUT_OF_RANGE)
        val isTimely = timeout.isPositive() && timeout <= RaftGroupBuilder.MAX_TIMEOUT
        if (!isTimely) fail(::timeout, RANGE, ViolationCodes.OUT_OF_RANGE)
    }

    override fun toString(): String = "RaftGroupConfiguration(peers=${peers.keys})"

    private companion object {
        private const val RANGE: String = "is out of its range"
        private const val MACHINE: String = "machine"
    }
}
