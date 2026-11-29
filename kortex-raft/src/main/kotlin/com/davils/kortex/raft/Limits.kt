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

/**
 * The limits of Raft. Every message a peer sends is checked against them before any work.
 *
 * @since 1.0.0
 */
public object Limits {
    /**
     * The most members of a group.
     *
     * @since 1.0.0
     */
    public const val MAX_MEMBERS: Int = 15

    /**
     * The most bytes of the command of an entry.
     *
     * @since 1.0.0
     */
    public const val MAX_ENTRY_BYTES: Int = 2_097_152

    /**
     * The most entries of one message.
     *
     * @since 1.0.0
     */
    public const val MAX_APPEND_ENTRIES: Int = 1_024

    /**
     * The most bytes of the entries of one message; a single entry may reach it alone.
     *
     * @since 1.0.0
     */
    public const val MAX_APPEND_BYTES: Long = 4_194_304L

    /**
     * The most bytes of a snapshot.
     *
     * @since 1.0.0
     */
    public const val MAX_SNAPSHOT_BYTES: Long = 268_435_456L

    /**
     * The most bytes of the context of a read.
     *
     * @since 1.0.0
     */
    public const val MAX_CONTEXT_BYTES: Int = 64

    /**
     * The most messages a leader sends to one member before it hears back.
     *
     * @since 1.0.0
     */
    public const val MAX_INFLIGHT: Int = 256
}
