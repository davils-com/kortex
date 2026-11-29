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

import kotlinx.io.bytestring.ByteString

/**
 * The state a Raft group replicates. Every member applies the same commands in the same order, so that every state
 * machine passes through the same states.
 *
 * Foreign code: the node calls it from one coroutine at a time and contains what it throws; an apply or a restore
 * that throws stops the node, because it could no longer stay in step with its group.
 *
 * @since 1.0.0
 */
public interface StateMachine {
    /**
     * Applies a committed command; must be deterministic.
     *
     * @param index the position of the command.
     * @param command the command.
     * @return the result for the member that proposed it.
     * @since 1.0.0
     */
    public suspend fun apply(index: LogIndex, command: ByteString): ByteString

    /**
     * Returns the whole state, for a snapshot.
     *
     * @return the state.
     * @since 1.0.0
     */
    public suspend fun snapshot(): ByteString

    /**
     * Replaces the whole state with that of a snapshot.
     *
     * @param snapshot the state.
     * @since 1.0.0
     */
    public suspend fun restore(snapshot: ByteString)
}
