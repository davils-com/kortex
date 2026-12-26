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

package com.davils.kortex.addon.authservice.fixture

import com.davils.krypt.tls.TlsContext
import java.io.BufferedReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.concurrent.thread
import kotlin.io.encoding.Base64

private const val WAITING: Int = 10
private val replies: Map<String, String> = mapOf(
    "EHLO" to "250-localhost\r\n250 AUTH PLAIN",
    "AUTH" to "235 welcome",
    "DATA" to "354 go on",
    "QUIT" to "221 bye",
)

internal class MailServer(tls: TlsContext?) : AutoCloseable {
    val mails: ConcurrentLinkedQueue<String> = ConcurrentLinkedQueue()
    val phrases: ConcurrentLinkedQueue<String> = ConcurrentLinkedQueue()
    private val socket: ServerSocket = tls?.let(::secured) ?: ServerSocket(0, WAITING, InetAddress.getLoopbackAddress())
    val port: Int get() = socket.localPort

    init {
        thread(isDaemon = true, name = "mail-server") { accept() }
    }

    override fun close() {
        socket.close()
    }

    private fun secured(tls: TlsContext): ServerSocket {
        val factory = tls.sslContext.serverSocketFactory
        return factory.createServerSocket(0, WAITING, InetAddress.getLoopbackAddress())
    }

    private fun accept() {
        while (!socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: return
            thread(isDaemon = true, name = "mail-session") {
                val _ = runCatching { client.use(::serve) }
            }
        }
    }

    private fun serve(client: Socket) {
        val lines = client.getInputStream().bufferedReader()
        client.say("220 localhost")
        while (true) {
            val line = lines.readLine() ?: return
            client.say(replyTo(line))
            if (line == "DATA") mails += textOf(lines)
            if (line == "DATA") client.say("250 stored")
        }
    }

    private fun replyTo(line: String): String {
        val command = line.substringBefore(' ').uppercase()
        if (command == "AUTH") phrases += phraseOf(line.substringAfterLast(' '))
        return replies[command] ?: "250 fine"
    }

    private fun phraseOf(sent: String): String {
        val decoded = Base64.decode(sent).decodeToString()
        return decoded.substringAfterLast('\u0000')
    }

    private fun textOf(lines: BufferedReader): String {
        val text = generateSequence { lines.readLine() }.takeWhile { line -> line != "." }
        return text.joinToString("\n")
    }

    private fun Socket.say(text: String) {
        val output = getOutputStream()
        output.write("$text\r\n".encodeToByteArray())
        output.flush()
    }
}
