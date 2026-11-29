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

import com.davils.kore.core.principal.principal
import com.davils.kore.core.principal.withPrincipal
import com.davils.kortex.client.Clients
import com.davils.kortex.client.Discovery
import com.davils.kortex.raft.Entry
import com.davils.kortex.raft.LogIndex
import com.davils.kortex.raft.Membership
import com.davils.kortex.raft.Message
import com.davils.kortex.raft.NodeId
import com.davils.kortex.raft.Payload
import com.davils.kortex.raft.RaftPeer
import com.davils.kortex.raft.Snapshot
import com.davils.kortex.raft.Term
import com.davils.kortex.raft.internal.transport.fixture.Recorded
import com.davils.kortex.raft.internal.transport.fixture.Stuck
import com.davils.kortex.raft.internal.wire.RaftWire
import com.davils.kortex.raft.internal.wire.chunksOf
import com.davils.kortex.testing.withTestService
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val PRINCIPAL: String = "spiffe://kortex.test/service/two"
private const val QUEUED: Int = 3
private const val VIA: String = "store-2"

private val deliveryTimeout: Duration = 1.seconds

private val first: NodeId = NodeId(1L)
private val second: NodeId = NodeId(2L)
private val stranger: NodeId = NodeId(Long.MAX_VALUE)
private val one: Term = Term(1L)

private fun deliveryOf(capacity: Int, batchBytes: Long): Delivery =
    Delivery(capacity = capacity, batchBytes = batchBytes, chunkBytes = 2, timeout = deliveryTimeout)

private fun timeoutTo(to: NodeId): Message = Message.TimeoutNow(from = first, to = to, term = one)

private fun appendTo(to: NodeId): Message {
    val entry = Entry(index = LogIndex(1L), term = one, payload = Payload.Command("c".encodeToByteString()))
    return Message.Append(
        from = first,
        to = to,
        term = one,
        prevIndex = LogIndex(0L),
        prevTerm = Term(0L),
        entries = listOf(entry),
        commit = LogIndex(0L),
    )
}

private fun snapshotTo(to: NodeId): Message.InstallSnapshot {
    val snapshot = Snapshot(
        index = LogIndex(1L),
        term = one,
        membership = Membership(setOf(first)),
        data = "abcd".encodeToByteString(),
    )
    return Message.InstallSnapshot(from = first, to = to, term = one, snapshot = snapshot)
}

@OptIn(ExperimentalCoroutinesApi::class)
class TransportTest : FunSpec({
    context("the transport") {
        test("batches the messages for a peer, sends a snapshot in chunks and drops what it cannot reach") {
            runTest {
                val courier = Recorded()
                val transport = PeerTransport(
                    scope = backgroundScope,
                    dispatcher = StandardTestDispatcher(testScheduler),
                    couriers = { peer -> courier.takeIf { peer == second } },
                    delivery = deliveryOf(capacity = 2, batchBytes = 1L shl 20),
                )
                transport.send(appendTo(second))
                transport.send(snapshotTo(second))
                transport.send(timeoutTo(second))
                transport.send(timeoutTo(stranger))
                runCurrent()
                courier.batches shouldBe listOf(listOf(appendTo(second)))
                courier.chunks.size shouldBe 2
                courier.isBroken = true
                transport.send(timeoutTo(second))
                runCurrent()
                transport.close()
            }
        }

        test("sends a message alone that is larger than a batch") {
            runTest {
                val courier = Recorded()
                val outbox = Outbox(courier = courier, delivery = deliveryOf(capacity = 4, batchBytes = 1L))
                outbox.offer(timeoutTo(second)) shouldBe true
                outbox.offer(timeoutTo(second)) shouldBe true
                val running = launch { outbox.run() }
                advanceUntilIdle()
                outbox.close()
                running.join()
                courier.batches.size shouldBe 2
            }
        }
    }

    context("a peer that never answers") {
        test("holds up its messages only until the timeout and gets only the first chunk of a snapshot") {
            runTest {
                val courier = Stuck()
                val outbox = Outbox(courier = courier, delivery = deliveryOf(capacity = 4, batchBytes = 1L))
                outbox.offer(timeoutTo(second))
                outbox.offer(snapshotTo(second))
                outbox.offer(timeoutTo(second))
                val running = launch { outbox.run() }
                advanceUntilIdle()
                outbox.close()
                running.join()
                courier.calls shouldBe QUEUED
                currentTime shouldBe (deliveryTimeout * QUEUED).inWholeMilliseconds
            }
        }
    }

    context("the couriers") {
        test("reach a configured peer through its target and nobody else") {
            val peers = mapOf(second.value to RaftPeer(node = second, principal = PRINCIPAL, via = VIA))
            Couriers(peers = peers, clients = { null }).of(second) shouldBe null
            withTestService(configure = { install(Clients) { discovery = Discovery { _ -> emptyList() } } }) { tested ->
                val clients = checkNotNull(tested.plugin(Clients))
                val couriers = Couriers(peers = peers, clients = { clients })
                couriers.of(stranger) shouldBe null
                couriers.of(second).shouldBeInstanceOf<ClientCourier>()
            }
        }
    }

    context("the receiver") {
        test("hands on only what the configured principal of its sender sent") {
            runTest {
                val received = mutableListOf<Message>()
                val receiver = Receiver(sink = { message -> received += message }, principals = mapOf(1L to PRINCIPAL))
                val batch = RaftWire.encode(listOf(timeoutTo(second)))
                receiver.deliver(batch)
                withPrincipal(principal("spiffe://kortex.test/service/other")) { receiver.deliver(batch) }
                withPrincipal(principal(PRINCIPAL)) { receiver.deliver(batch) }
                received shouldBe listOf(timeoutTo(second))
                val chunks = chunksOf(snapshotTo(second), 8).map(RaftWire::encode)
                receiver.deliverChunk(chunks.single())
                Receiver(
                    sink = { message -> received += message },
                    principals = emptyMap(),
                ).deliverChunk(chunks.single())
                withPrincipal(principal(PRINCIPAL)) { receiver.deliverChunk(chunks.single()) }
                withPrincipal(principal(PRINCIPAL)) { receiver.deliverChunk(ByteString()) }
                received.last() shouldBe snapshotTo(second)
                received.size shouldBe 2
            }
        }
    }
})
