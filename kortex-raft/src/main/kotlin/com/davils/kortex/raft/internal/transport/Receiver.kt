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

package com.davils.kortex.raft.internal.transport

import com.davils.kore.core.principal.currentPrincipal
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.api.operation.RaftDeliverChunkResponse
import com.davils.kortex.raft.api.operation.RaftDeliverResponse
import com.davils.kortex.raft.api.server.RaftPeersService
import com.davils.kortex.raft.internal.wire.Assembly
import com.davils.kortex.raft.internal.wire.RaftWire
import kotlinx.io.bytestring.ByteString

internal class Receiver(private val sink: suspend (Message) -> Unit, private val principals: Map<Long, String>) :
    RaftPeersService {
    private val assembly: Assembly = Assembly()

    override suspend fun deliver(body: ByteString): RaftDeliverResponse {
        val caller = currentPrincipal()?.id
        val messages = RaftWire.decode(body).filter { message -> isSentBy(message.from, caller) }
        messages.forEach { message -> sink(message) }
        return RaftDeliverResponse.NoContent
    }

    override suspend fun deliverChunk(body: ByteString): RaftDeliverChunkResponse {
        val caller = currentPrincipal()?.id
        val chunk = RaftWire.decodeChunk(body)?.takeIf { found -> principals[found.from] == caller && caller != null }
        val snapshot: Message? = chunk?.let { found -> assembly.accept(found) }
        snapshot?.let { message -> sink(message) }
        return RaftDeliverChunkResponse.NoContent
    }

    private fun isSentBy(from: NodeId, caller: String?): Boolean = caller != null && principals[from.value] == caller
}
