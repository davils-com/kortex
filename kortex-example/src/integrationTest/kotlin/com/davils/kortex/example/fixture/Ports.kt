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

package com.davils.kortex.example.fixture

import java.net.InetSocketAddress
import java.nio.channels.ServerSocketChannel

internal const val LOOPBACK: String = "127.0.0.1"

internal fun freePorts(count: Int): List<Int> {
    val channels = List(count) { ServerSocketChannel.open().bind(InetSocketAddress(LOOPBACK, 0)) }
    val ports = channels.map { channel -> channel.socket().localPort }
    channels.forEach(ServerSocketChannel::close)
    return ports
}
