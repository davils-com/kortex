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

package com.davils.kortex.network.server.internal.tls

import java.nio.ByteBuffer
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLEngineResult.HandshakeStatus

private const val MAX_ROUNDS: Int = 32
private const val PACKETS: Int = 4

internal class Handshake(private val client: SSLEngine, private val server: SSLEngine) {
    private val toServer: ByteBuffer = ByteBuffer.allocate(client.session.packetBufferSize * PACKETS)
    private val toClient: ByteBuffer = ByteBuffer.allocate(server.session.packetBufferSize * PACKETS)

    fun succeeds(): Boolean {
        client.beginHandshake()
        server.beginHandshake()
        var rounds = 0
        while (!isDone() && rounds < MAX_ROUNDS) {
            advance(engine = client, incoming = toClient, outgoing = toServer)
            advance(engine = server, incoming = toServer, outgoing = toClient)
            rounds += 1
        }
        return isDone()
    }

    private fun isDone(): Boolean =
        listOf(client, server).all { engine -> engine.handshakeStatus == HandshakeStatus.NOT_HANDSHAKING }

    private fun advance(engine: SSLEngine, incoming: ByteBuffer, outgoing: ByteBuffer) {
        runTasks(engine)
        if (engine.handshakeStatus == HandshakeStatus.NEED_WRAP) wrap(engine, outgoing)
        if (engine.handshakeStatus == HandshakeStatus.NEED_UNWRAP) unwrap(engine, incoming)
        runTasks(engine)
    }

    private fun wrap(engine: SSLEngine, outgoing: ByteBuffer) {
        val _ = engine.wrap(ByteBuffer.allocate(0), outgoing)
    }

    private fun unwrap(engine: SSLEngine, incoming: ByteBuffer) {
        val received = ByteBuffer.allocate(engine.session.applicationBufferSize)
        incoming.flip()
        val _ = engine.unwrap(incoming, received)
        incoming.compact()
    }

    private fun runTasks(engine: SSLEngine) {
        generateSequence { engine.delegatedTask }.forEach(Runnable::run)
    }
}
