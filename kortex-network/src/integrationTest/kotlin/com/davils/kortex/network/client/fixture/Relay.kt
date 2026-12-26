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

package com.davils.kortex.network.client.fixture

import com.davils.konnect.core.port.Port
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.nio.channels.ServerSocketChannel
import java.nio.channels.SocketChannel
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

private const val BUFFER: Int = 16_384

internal class Relay(private val target: Port) : AutoCloseable {
    private val listener = ServerSocketChannel.open().bind(InetSocketAddress(LOOPBACK, 0))
    private val sockets = CopyOnWriteArrayList<SocketChannel>()
    private val switches = CopyOnWriteArrayList<AtomicBoolean>()

    val port: Port get() = Port(listener.socket().localPort)

    val connections: Int get() = switches.size

    init {
        background { while (true) connect(listener.accept()) }
    }

    fun silence() {
        switches.forEach { isSilent -> isSilent.set(true) }
    }

    override fun close() {
        listener.close()
        sockets.forEach(SocketChannel::close)
    }

    private fun connect(client: SocketChannel) {
        val server = SocketChannel.open(InetSocketAddress(LOOPBACK, target.value))
        val isSilent = AtomicBoolean()
        sockets += listOf(client, server)
        switches += isSilent
        background { copy(from = client, to = server, isSilent = isSilent) }
        background { copy(from = server, to = client, isSilent = isSilent) }
    }

    private fun copy(from: SocketChannel, to: SocketChannel, isSilent: AtomicBoolean) {
        val buffer = ByteBuffer.allocate(BUFFER)
        while (from.read(buffer) >= 0) {
            buffer.flip()
            while (!isSilent.get() && buffer.hasRemaining()) to.write(buffer)
            buffer.clear()
        }
        if (!isSilent.get()) to.close()
    }

    private fun background(work: () -> Unit) {
        Thread.ofVirtual().start {
            try {
                work()
            } catch (_: IOException) {
                Thread.currentThread().interrupt()
            }
        }
    }
}
