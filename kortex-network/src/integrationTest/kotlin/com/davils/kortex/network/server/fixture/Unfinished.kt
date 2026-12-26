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

package com.davils.kortex.network.server.fixture

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

private const val TEXT: String = "text/plain"
private const val PART: String = "part"
private const val DECLARED: Int = 100
private const val STREAM: Int = 1
private const val DATA_FRAME: Int = 0
private const val HEADERS_FRAME: Int = 1
private const val SETTINGS_FRAME: Int = 4
private const val END_HEADERS: Int = 4
private const val METHOD_POST: Int = 0x83
private const val SCHEME_HTTPS: Int = 0x87
private const val AUTHORITY: Int = 0x01
private const val PATH: Int = 0x04
private const val BYTE: Int = 8

private fun bytesOf(vararg lines: String): ByteArray {
    val text = lines.joinToString("\r\n")
    return text.encodeToByteArray()
}

private val contentType: List<Int> = listOf(0x0f, 0x10)

internal object Unfinished {
    val http1: ByteArray = bytesOf(
        "POST $UPLOAD_PATH HTTP/1.1",
        "Host: $LOOPBACK",
        "Content-Type: $TEXT",
        "Content-Length: $DECLARED",
        "",
        PART,
    )

    val http2: ByteArray = listOf(
        bytesOf("PRI * HTTP/2.0", "", "SM", "", ""),
        frame(type = SETTINGS_FRAME, flags = 0, stream = 0, payload = ByteArray(0)),
        frame(type = HEADERS_FRAME, flags = END_HEADERS, stream = STREAM, payload = headers()),
        frame(type = DATA_FRAME, flags = 0, stream = STREAM, payload = PART.encodeToByteArray()),
    ).reduce(ByteArray::plus)

    private fun headers(): ByteArray {
        val output = ByteArrayOutputStream()
        output.write(METHOD_POST)
        output.write(SCHEME_HTTPS)
        output.literal(listOf(AUTHORITY), LOOPBACK)
        output.literal(listOf(PATH), UPLOAD_PATH)
        output.literal(contentType, TEXT)
        return output.toByteArray()
    }

    private fun ByteArrayOutputStream.literal(name: List<Int>, value: String) {
        name.forEach(::write)
        write(value.length)
        write(value.encodeToByteArray())
    }

    private fun frame(type: Int, flags: Int, stream: Int, payload: ByteArray): ByteArray {
        val bytes = ByteArrayOutputStream()
        val output = DataOutputStream(bytes)
        output.writeByte(0)
        output.writeByte(payload.size shr BYTE)
        output.writeByte(payload.size)
        output.writeByte(type)
        output.writeByte(flags)
        output.writeInt(stream)
        output.write(payload)
        return bytes.toByteArray()
    }
}
