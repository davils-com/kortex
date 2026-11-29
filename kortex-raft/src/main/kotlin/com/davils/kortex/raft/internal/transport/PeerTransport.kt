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

import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.RaftTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

internal class PeerTransport(
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
    private val couriers: (NodeId) -> Courier?,
    private val delivery: Delivery,
) : RaftTransport {
    private val outboxes: ConcurrentHashMap<NodeId, Outbox> = ConcurrentHashMap()

    override suspend fun send(message: Message) {
        outboxOf(message.to)?.offer(message)
    }

    fun close() {
        outboxes.values.forEach(Outbox::close)
    }

    private fun outboxOf(peer: NodeId): Outbox? {
        val known = outboxes[peer]
        return known ?: couriers(peer)?.let { courier -> outboxes.computeIfAbsent(peer) { opened(courier) } }
    }

    private fun opened(courier: Courier): Outbox {
        val outbox = Outbox(courier = courier, delivery = delivery)
        scope.launch(dispatcher) { outbox.run() }
        return outbox
    }
}
