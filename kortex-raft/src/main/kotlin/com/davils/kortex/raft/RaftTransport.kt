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
 * How a member sends messages to its peers. Raft tolerates lost, late, repeated and reordered messages, so a send is
 * best effort: it hands the message on without waiting for the peer, and what it throws is ignored.
 *
 * @since 1.0.0
 */
public fun interface RaftTransport {
    /**
     * Hands a message on to its receiver.
     *
     * @param message the message.
     * @since 1.0.0
     */
    public suspend fun send(message: Message)
}
