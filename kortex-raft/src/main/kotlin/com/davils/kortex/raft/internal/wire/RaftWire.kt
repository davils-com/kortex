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

package com.davils.kortex.raft.internal.wire

import com.davils.kore.core.failure.contained
import com.davils.kortex.raft.Message
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.cbor.Cbor
import kotlinx.serialization.decodeFromByteArray
import kotlinx.serialization.encodeToByteArray

@OptIn(ExperimentalSerializationApi::class)
internal object RaftWire {
    private val cbor: Cbor = Cbor { ignoreUnknownKeys = true }

    fun encode(messages: List<Message>): ByteString {
        val batch = WireBatch(messages.mapNotNull(::wireOf))
        return ByteString(cbor.encodeToByteArray(batch))
    }

    fun decode(bytes: ByteString): List<Message> {
        val batch = contained { cbor.decodeFromByteArray<WireBatch>(bytes.toByteArray()) }.getOrNull()
        val messages = batch?.messages.orEmpty()
        return messages.mapNotNull { wire -> contained { messageOf(wire) }.getOrNull() }
    }

    fun encode(chunk: WireChunk): ByteString = ByteString(cbor.encodeToByteArray(chunk))

    fun decodeChunk(bytes: ByteString): WireChunk? =
        contained { cbor.decodeFromByteArray<WireChunk>(bytes.toByteArray()) }.getOrNull()
}
