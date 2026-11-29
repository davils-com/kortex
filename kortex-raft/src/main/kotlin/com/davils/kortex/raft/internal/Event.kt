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

package com.davils.kortex.raft.internal

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.RaftFailure
import kotlinx.coroutines.CompletableDeferred
import kotlinx.io.bytestring.ByteString

internal sealed interface Event {
    object Tick : Event

    object Stop : Event

    class Received(val message: Message) : Event

    class Propose(val payload: Payload.Command, val done: CompletableDeferred<Outcome<ByteString, RaftFailure>>) : Event

    class Change(val payload: Payload.Change, val done: CompletableDeferred<Outcome<Membership, RaftFailure>>) : Event

    class Read(val done: CompletableDeferred<Outcome<LogIndex, RaftFailure>>) : Event

    class Transfer(val to: NodeId, val done: CompletableDeferred<Outcome<Unit, RaftFailure>>) : Event
}
