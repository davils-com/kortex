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

/**
 * Why the core refused a proposal, a read, a transfer or a compaction.
 *
 * @since 1.0.0
 */
@DavilsInternal
public enum class Refusal {
    /**
     * Only the leader accepts it, or the member knows no leader to forward it to.
     *
     * @since 1.0.0
     */
    NotLeader,

    /**
     * The leader hands its leadership over.
     *
     * @since 1.0.0
     */
    TransferInProgress,

    /**
     * A change of the members is not applied yet.
     *
     * @since 1.0.0
     */
    ChangePending,

    /**
     * The change or the transfer does not fit the members.
     *
     * @since 1.0.0
     */
    InvalidChange,

    /**
     * The command is larger than [com.davils.kortex.raft.Limits.MAX_ENTRY_BYTES].
     *
     * @since 1.0.0
     */
    TooLarge,

    /**
     * The position is not applied yet or already compacted.
     *
     * @since 1.0.0
     */
    InvalidIndex,
}
