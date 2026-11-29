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

package com.davils.kortex.raft.internal.transport.fixture

import com.davils.kortex.raft.Message
import com.davils.kortex.raft.internal.transport.Courier
import com.davils.kortex.raft.internal.wire.RaftWire
import kotlinx.io.bytestring.ByteString

internal class Recorded : Courier {
    val batches: MutableList<List<Message>> = mutableListOf()
    val chunks: MutableList<ByteString> = mutableListOf()
    var isBroken: Boolean = false

    override suspend fun deliver(batch: ByteString) {
        check(!isBroken) { "The peer is gone" }
        batches += RaftWire.decode(batch)
    }

    override suspend fun deliverChunk(chunk: ByteString) {
        check(!isBroken) { "The peer is gone" }
        chunks += chunk
    }
}
