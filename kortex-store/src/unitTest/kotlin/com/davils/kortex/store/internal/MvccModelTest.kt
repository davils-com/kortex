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

package com.davils.kortex.store.internal

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyRange
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Revision
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.Txn
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.string
import io.kotest.property.arbitrary.triple
import io.kotest.property.checkAll
import kotlinx.io.bytestring.encodeToByteString

private const val QUOTA: Long = 67_108_864L
private const val MAX_COMMANDS: Int = 40
private const val MAX_VALUE: Int = 3

private val names: List<String> = listOf("a", "ab", "abc", "b", "ba")

private fun Mvcc.snapshot(revision: Revision): Map<String, String> {
    val found = checkNotNull(range(Operation.Range(KeyRange.All, revision = revision)).getOrNull())
    return found.values.associate { value ->
        value.key.bytes
            .toByteArray()
            .decodeToString() to value.value.toByteArray().decodeToString()
    }
}

private val operations: List<(String, String) -> Operation> = listOf(
    { name, value -> Operation.Put(Key.of(name), value.encodeToByteString()) },
    { name, _ -> Operation.Delete(KeyRange.Single(Key.of(name))) },
    { name, _ -> Operation.Delete(KeyRange.Prefix(Key.of(name))) },
)

private val changes: List<(MutableMap<String, String>, String, String) -> Unit> = listOf(
    { model, name, value -> model[name] = value },
    { model, name, _ -> model.remove(name) },
    { model, name, _ -> model.keys.removeAll { key -> key.startsWith(name) } },
)

class MvccModelTest : FunSpec({
    context("every history of writes") {
        test("reads at every revision what a map of snapshots holds") {
            val command = Arb.triple(
                arbA = Arb.int(operations.indices),
                arbB = Arb.int(names.indices),
                arbC = Arb.string(maxSize = MAX_VALUE),
            )
            checkAll(Arb.list(command, 1..MAX_COMMANDS)) { commands ->
                val mvcc = Mvcc(quotaBytes = QUOTA, maxLeases = 1)
                val model = mutableMapOf<String, String>()
                val snapshots = mutableListOf<Map<String, String>>(emptyMap(), emptyMap())
                commands.forEach { (kind, index, value) ->
                    val before = mvcc.revision
                    val operation = operations[kind](names[index], value)
                    mvcc.txn(Txn(compares = emptyList(), success = listOf(operation)))
                    changes[kind](model, names[index], value)
                    if (mvcc.revision != before) snapshots += model.toMap()
                    mvcc.snapshot(mvcc.revision) shouldBe model
                }
                snapshots.indices.drop(1).forEach { revision ->
                    mvcc.snapshot(Revision(revision.toLong())) shouldBe snapshots[revision]
                }
                val middle = Revision((mvcc.revision.value + 1) / 2)
                mvcc.compact(middle)
                for (revision in middle.value..mvcc.revision.value) {
                    mvcc.snapshot(Revision(revision)) shouldBe snapshots[revision.toInt()]
                }
                val compactedAway = mvcc.range(Operation.Range(KeyRange.All, revision = Revision(middle.value - 1)))
                compactedAway.failureOrNull() shouldBe StoreFailure.Compacted(middle)
                mvcc.compacted shouldBe middle
                mvcc.liveKeys shouldBe model.size.toLong()
                (mvcc.compact(middle).failureOrNull() is StoreFailure.Compacted) shouldBe true
            }
        }
    }
})
