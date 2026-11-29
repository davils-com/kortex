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

@file:OptIn(ExperimentalSerializationApi::class)

package com.davils.kortex.store.internal.replication

import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.Txn
import com.davils.kortex.store.fixture.bytesOf
import com.davils.kortex.store.fixture.keyOf
import com.davils.kortex.store.internal.Mvcc
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.cbor.Cbor
import kotlin.time.Duration.Companion.seconds

private const val QUOTA: Long = 1_048_576L
private const val LEASES: Int = 8
private const val UNKNOWN: Int = 99

private val request: ByteString = bytesOf("request")
private val lease: LeaseId = LeaseId(7L)
private val other: LeaseId = LeaseId(Long.MAX_VALUE)
private val complete: Cbor = Cbor { encodeDefaults = true }
private val sparse: Cbor = Cbor

private val ranges: List<KeyRange> = listOf(
    KeyRange.Single(keyOf("a")),
    KeyRange.Prefix(keyOf("a")),
    KeyRange.Between(start = keyOf("a"), end = keyOf("b")),
    KeyRange.From(keyOf("a")),
    KeyRange.All,
)

private val compares: List<Compare> = listOf(
    Compare.Value(key = keyOf("a"), comparison = Comparison.Equal, value = bytesOf("v")),
    Compare.Version(key = keyOf("a"), comparison = Comparison.Greater, version = 1L),
    Compare.CreateRevision(key = keyOf("a"), comparison = Comparison.Less, revision = Revision(2L)),
    Compare.ModRevision(key = keyOf("a"), comparison = Comparison.NotEqual, revision = Revision(3L)),
    Compare.Lease(key = keyOf("a"), comparison = Comparison.Equal, lease = lease),
    Compare.Lease(key = keyOf("a"), comparison = Comparison.Equal, lease = null),
)

private val operations: List<Operation> = ranges.map { range ->
    Operation.Range(range = range, limit = 2, revision = Revision(1L), isKeysOnly = true, isCountOnly = true)
} +
    ranges.map { range -> Operation.Delete(range = range, isPreviousReturned = true) } +
    listOf(
        Operation.Range(KeyRange.All),
        Operation.Put(key = keyOf("a"), value = bytesOf("v"), lease = lease, isPreviousReturned = true),
        Operation.Put(key = keyOf("b"), value = bytesOf("w")),
    )

private val commands: List<Command<*>> = listOf(
    Command.Write(request = request, txn = Txn(compares = compares, success = operations, failure = operations)),
    Command.Compact(request = request, revision = Revision(4L)),
    Command.Grant(request = request, lease = lease, ttl = 5.seconds, owner = "spiffe://kortex.test/service/a"),
    Command.Grant(request = request, lease = lease, ttl = 5.seconds, owner = null),
    Command.Revoke(request = request, lease = lease),
    Command.Renew(request = request, lease = lease),
)

private fun decodedOf(wire: WireCommand, cbor: Cbor = sparse): Command<*>? =
    ReplicationCodec.commandOf(ByteString(cbor.encodeToByteArray(WireCommand.serializer(), wire)))

private fun imageOf(mvcc: Mvcc, cbor: Cbor): ByteString = ByteString(
    cbor.encodeToByteArray(WireImage.serializer(), mvcc.image()),
)

class ReplicationCodecTest : FunSpec({
    context("a command") {
        test("comes back as it was written, with or without the fields at their defaults") {
            commands.forEach { command ->
                val encoded = ReplicationCodec.encode(command)
                val sparseCopy = checkNotNull(ReplicationCodec.commandOf(encoded))
                ReplicationCodec.encode(sparseCopy) shouldBe encoded
                val completeCopy = checkNotNull(decodedOf(wireOf(command), cbor = complete))
                ReplicationCodec.encode(completeCopy) shouldBe encoded
            }
        }

        test("that names what does not exist or lacks what it needs is no command") {
            val key = bytesOf("a").toByteArray()
            val broken = listOf(
                WireCommand(kind = UNKNOWN, request = key),
                WireCommand(kind = 0, request = key, success = listOf(WireOperation(kind = UNKNOWN))),
                WireCommand(kind = 0, request = key, success = listOf(WireOperation(kind = 0))),
                WireCommand(kind = 0, request = key, success = listOf(WireOperation(kind = 1, key = key))),
                WireCommand(kind = 0, request = key, success = listOf(WireOperation(kind = 1))),
                WireCommand(kind = 0, request = key, success = listOf(WireOperation(kind = 2))),
                WireCommand(
                    kind = 0,
                    request = key,
                    success = listOf(WireOperation(kind = 0, range = WireRange(kind = UNKNOWN))),
                ),
                WireCommand(
                    kind = 0,
                    request = key,
                    compares = listOf(WireCompare(kind = UNKNOWN, key = key, comparison = 0)),
                ),
                WireCommand(
                    kind = 0,
                    request = key,
                    compares = listOf(WireCompare(kind = 0, key = key, comparison = 0)),
                ),
                WireCommand(
                    kind = 0,
                    request = key,
                    compares = listOf(WireCompare(kind = 1, key = key, comparison = UNKNOWN)),
                ),
                WireCommand(kind = 1, request = key, revision = -1L),
            )
            broken.mapNotNull { wire -> decodedOf(wire) }.shouldBeEmpty()
            ReplicationCodec.commandOf(ByteString()) shouldBe null
        }
    }

    context("the image of a store") {
        test("restores its keys, history, changes and leases, with or without the fields at their defaults") {
            val mvcc = Mvcc(quotaBytes = QUOTA, maxLeases = LEASES)
            mvcc.grant(id = lease, ttl = 5.seconds, owner = "spiffe://kortex.test/service/a")
            mvcc.grant(id = other, ttl = 5.seconds, owner = null)
            val writes = Txn(
                compares = emptyList(),
                success = listOf(
                    Operation.Put(key = keyOf("a"), value = bytesOf("1"), lease = lease),
                    Operation.Put(key = keyOf("b"), value = bytesOf("2")),
                ),
            )
            mvcc.txn(writes)
            mvcc.txn(Txn(compares = emptyList(), success = listOf(Operation.Delete(KeyRange.Single(keyOf("b"))))))
            mvcc.txn(
                Txn(compares = emptyList(), success = listOf(Operation.Put(key = keyOf("b"), value = bytesOf("3")))),
            )
            mvcc.compact(Revision(2L))
            listOf(sparse, complete).forEach { cbor ->
                val restored = Mvcc(quotaBytes = QUOTA, maxLeases = LEASES)
                restored.restore(ReplicationCodec.imageOf(imageOf(mvcc, cbor)))
                imageOf(restored, sparse) shouldBe imageOf(mvcc, sparse)
                checkNotNull(restored.leaseOf(lease)).keys.size shouldBe 1
            }
        }
    }
})
