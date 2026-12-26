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

package com.davils.kortex.agent.fixture

import com.davils.konnect.core.port.Port
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread

private const val BUFFER: Int = 8_192
private const val BACKLOG: Int = 50

internal class BreakingProxy(private val target: Port) : AutoCloseable {
    private val listening = ServerSocket(0, BACKLOG, InetAddress.getByName(LOOPBACK))
    private val open = ConcurrentLinkedQueue<Socket>()

    @Volatile
    private var isWithholding = false

    val port: Port get() = Port(listening.localPort)

    init {
        thread(isDaemon = true) { contained { while (true) connect(listening.accept()) } }
    }

    fun withholdAnswers() {
        isWithholding = true
    }

    fun breakConnections() {
        generateSequence(open::poll).forEach(Socket::close)
        isWithholding = false
    }

    override fun close() {
        listening.close()
        breakConnections()
    }

    private fun connect(accepted: Socket) {
        val reached = Socket(LOOPBACK, target.value)
        open += listOf(accepted, reached)
        copying(from = accepted, to = reached) { true }
        copying(from = reached, to = accepted) { !isWithholding }
    }

    private fun copying(from: Socket, to: Socket, isForwarded: () -> Boolean) {
        thread(isDaemon = true) {
            contained { copy(from = from.getInputStream(), to = to, isForwarded = isForwarded) }
        }
    }

    private fun copy(from: InputStream, to: Socket, isForwarded: () -> Boolean) {
        val buffer = ByteArray(BUFFER)
        val output = to.getOutputStream()
        generateSequence { from.read(buffer).takeIf { count -> count >= 0 } }.forEach { count ->
            if (isForwarded()) output.write(buffer, 0, count)
        }
        to.close()
    }

    private fun contained(block: () -> Unit) {
        val _ = runCatching(block)
    }
}
