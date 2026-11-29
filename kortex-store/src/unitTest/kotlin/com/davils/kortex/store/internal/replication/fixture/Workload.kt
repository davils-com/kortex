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

package com.davils.kortex.store.internal.replication.fixture

import com.davils.kortex.fixture.raft.SplitMix
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.Txn
import kotlinx.io.bytestring.encodeToByteString

private const val MAX_COMPARES: Int = 3
private const val MAX_OPERATIONS: Int = 4
private const val MAX_LIMIT: Int = 5
private const val MAX_NUMBER: Int = 6

private val names: List<String> = listOf("a", "ab", "abc", "b", "ba", "c")

internal class Workload(seed: Long) {
    private val random: SplitMix = SplitMix(seed)

    fun txn(): Txn = Txn(
        compares = List(random.nextInt(MAX_COMPARES + 1)) { compare() },
        success = List(random.nextInt(MAX_OPERATIONS + 1)) { operation() },
        failure = List(random.nextInt(MAX_OPERATIONS + 1)) { operation() },
    )

    fun revision(): Revision = Revision(random.nextInt(MAX_NUMBER).toLong())

    private fun key(): Key = Key.of(names[random.nextInt(names.size)])

    private fun number(): Long = random.nextInt(MAX_NUMBER).toLong()

    private fun comparison(): Comparison = Comparison.entries[random.nextInt(Comparison.entries.size)]

    private fun range(): KeyRange {
        val ranges = listOf(
            { KeyRange.Single(key()) },
            { KeyRange.Prefix(key()) },
            { between(key()) },
            { KeyRange.From(key()) },
            { KeyRange.All },
        )
        return ranges[random.nextInt(ranges.size)]()
    }

    private fun between(end: Key): KeyRange {
        val start = Key.of("a")
        return KeyRange.All.takeUnless { start < end } ?: KeyRange.Between(start = start, end = end)
    }

    private fun compare(): Compare {
        val compares = listOf(
            { Compare.Value(key = key(), comparison = comparison(), value = "v${number()}".encodeToByteString()) },
            { Compare.Version(key = key(), comparison = comparison(), version = number()) },
            { Compare.CreateRevision(key = key(), comparison = comparison(), revision = Revision(number())) },
            { Compare.ModRevision(key = key(), comparison = comparison(), revision = Revision(number())) },
            { Compare.Lease(key = key(), comparison = comparison(), lease = null) },
        )
        return compares[random.nextInt(compares.size)]()
    }

    private fun operation(): Operation {
        val operations = listOf(
            {
                Operation.Range(
                    range = range(),
                    limit = 1 + random.nextInt(MAX_LIMIT),
                    revision = revision().takeIf { random.nextInt(2) == 0 },
                    isKeysOnly = random.nextInt(2) == 0,
                    isCountOnly = random.nextInt(2) == 0,
                )
            },
            {
                Operation.Put(
                    key = key(),
                    value = "v${number()}".encodeToByteString(),
                    isPreviousReturned = random.nextInt(2) == 0,
                )
            },
            { Operation.Delete(range = range(), isPreviousReturned = random.nextInt(2) == 0) },
        )
        return operations[random.nextInt(operations.size)]()
    }
}
