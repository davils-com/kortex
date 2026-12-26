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

import java.net.InetSocketAddress
import java.net.SocketAddress
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.concurrent.atomics.minusAssign

@OptIn(ExperimentalAtomicApi::class)
internal class Handshakes(private val limit: Int) {
    private val share: Int = (limit + 1) / 2
    private val taken: AtomicInt = AtomicInt(0)
    private val sources: ConcurrentHashMap<List<Byte>, Int> = ConcurrentHashMap()

    val running: Int get() = taken.load()

    fun take(peer: SocketAddress?): HandshakeRefusal? {
        val isWithinLimit = taken.incrementAndFetch() <= limit
        val count = sources.merge(sourceOf(peer), 1, Int::plus) ?: 1
        val isWithinShare = count <= share
        val refusal = HandshakeRefusal.Limit.takeUnless { isWithinLimit }
            ?: HandshakeRefusal.Source.takeUnless { isWithinShare }
        if (refusal != null) release(peer)
        return refusal
    }

    fun release(peer: SocketAddress?) {
        val _ = sources.computeIfPresent(sourceOf(peer)) { _, count -> (count - 1).takeIf { rest -> rest > 0 } }
        taken -= 1
    }

    private fun sourceOf(peer: SocketAddress?): List<Byte> {
        val address = (peer as? InetSocketAddress)?.address
        val bytes = address?.address ?: return emptyList()
        return bytes.take(NETWORK_BYTES)
    }

    private companion object {
        private const val NETWORK_BYTES: Int = 8
    }
}
