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
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.HardState
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.Snapshot

/**
 * What a core asks its driver to do, in this order: keep the hard state, the snapshot and the entries, then send the
 * messages, then apply the snapshot and the committed entries, then hand it back to [RaftCore.advance].
 *
 * @property hardState the hard state to keep, or null when it did not change.
 * @property entries the entries to keep, which replace every kept entry from the first of them on.
 * @property snapshot the snapshot to keep and to apply, or null.
 * @property committed the committed entries to apply, in their order.
 * @property messages the messages to send.
 * @property reads the reads the leader confirmed.
 * @property forwards the answers of the leader to the commands this member forwarded.
 * @since 1.0.0
 */
@DavilsInternal
public class Ready(
    public val hardState: HardState?,
    public val entries: List<Entry>,
    public val snapshot: Snapshot?,
    public val committed: List<Entry>,
    public val messages: List<Message>,
    public val reads: List<ReadState>,
    public val forwards: List<Forward>,
) {
    /**
     * Whether there is nothing to do.
     *
     * @since 1.0.0
     */
    public val isEmpty: Boolean
        get() = hardState == null &&
            entries.isEmpty() &&
            snapshot == null &&
            committed.isEmpty() &&
            messages.isEmpty() &&
            reads.isEmpty() &&
            forwards.isEmpty()

    override fun toString(): String =
        "Ready(entries=${entries.size}, committed=${committed.size}, messages=${messages.size}, reads=${reads.size})"
}
