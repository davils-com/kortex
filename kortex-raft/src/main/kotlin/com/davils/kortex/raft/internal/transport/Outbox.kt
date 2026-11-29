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

import com.davils.kore.core.failure.attempted
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.internal.wire.RaftWire
import com.davils.kortex.raft.internal.wire.chunksOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull

internal class Outbox(private val courier: Courier, private val delivery: Delivery) {
    private val queue: Channel<Message> = Channel(delivery.capacity)

    fun offer(message: Message): Boolean = queue.trySend(message).isSuccess

    fun close() {
        queue.close()
    }

    suspend fun run() {
        for (first in queue) send(collected(first))
    }

    private fun collected(first: Message): List<Message> {
        val batch = mutableListOf(first)
        var bytes = sizeOf(first)
        while (bytes < delivery.batchBytes) {
            val next = queue.tryReceive().getOrNull() ?: break
            batch += next
            bytes += sizeOf(next)
        }
        return batch
    }

    private suspend fun send(batch: List<Message>) {
        val messages = batch.filterNot { message -> message is Message.InstallSnapshot }
        if (messages.isNotEmpty()) delivered { courier.deliver(RaftWire.encode(messages)) }
        val snapshots = batch.filterIsInstance<Message.InstallSnapshot>()
        snapshots.forEach { snapshot ->
            val chunks = chunksOf(snapshot, delivery.chunkBytes).map(RaftWire::encode)
            chunks.all { chunk -> delivered { courier.deliverChunk(chunk) } }
        }
    }

    private suspend fun delivered(call: suspend () -> Unit): Boolean {
        val outcome = attempted { withTimeoutOrNull(delivery.timeout) { call() } }
        return outcome.getOrNull() != null
    }

    private fun sizeOf(message: Message): Long {
        val entries = (message as? Message.Append)?.entries.orEmpty()
        return MESSAGE_OVERHEAD + entries.sumOf(Entry::size)
    }

    private companion object {
        private const val MESSAGE_OVERHEAD: Long = 64L
    }
}
