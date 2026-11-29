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
import com.davils.kortex.raft.Snapshot

/**
 * What a member kept before it stopped, from which its core starts again.
 *
 * @property hardState the term, the vote and the commit.
 * @property snapshot the newest snapshot, or null.
 * @property entries the entries after the snapshot, in their order.
 * @since 1.0.0
 */
@DavilsInternal
public class Restored(
    public val hardState: HardState,
    public val snapshot: Snapshot?,
    public val entries: List<Entry>,
) {
    /**
     * Whether nothing was kept.
     *
     * @since 1.0.0
     */
    public val isEmpty: Boolean get() = hardState == HardState.INITIAL && snapshot == null && entries.isEmpty()

    override fun toString(): String = "Restored($hardState, ${entries.size} entries)"

    /**
     * The state of a member that never ran.
     *
     * @since 1.0.0
     */
    public companion object {
        /**
         * Nothing kept.
         *
         * @since 1.0.0
         */
        public val EMPTY: Restored = Restored(hardState = HardState.INITIAL, snapshot = null, entries = emptyList())
    }
}
