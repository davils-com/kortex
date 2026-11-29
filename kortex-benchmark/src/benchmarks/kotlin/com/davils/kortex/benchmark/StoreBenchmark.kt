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

package com.davils.kortex.benchmark

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.store.Compare
import com.davils.kortex.store.Comparison
import com.davils.kortex.store.Key
import com.davils.kortex.store.KeyValue
import com.davils.kortex.store.Operation
import com.davils.kortex.store.Store
import com.davils.kortex.store.StoreClient
import com.davils.kortex.store.Txn
import com.davils.kortex.store.TxnResult
import com.davils.kortex.store.get
import com.davils.kortex.store.put
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

@State(Scope.Benchmark)
class StoreBenchmark {
    private val key: Key = Key.of("/benchmark/store")
    private val value: ByteString = "x".repeat(VALUE_BYTES).encodeToByteString()
    private var harness: Harness? = null
    private var client: StoreClient? = null

    @Setup
    fun prepare() {
        val opened = Harness()
        harness = opened
        val running = opened.start(name = "store-benchmark") { install(Store) { } }
        val store = checkNotNull(running.plugin(Store)) { "The store did not start" }
        client = store.client
        checkNotNull(put()) { "The store refused a write" }
    }

    @TearDown
    fun release() {
        harness?.close()
    }

    @Benchmark
    fun put(): Any? = on { opened -> opened.put(key, value).getOrNull() }

    @Benchmark
    fun get(): KeyValue? = on { opened -> opened.get(key).getOrNull() }

    @Benchmark
    fun txn(): TxnResult? = on { opened ->
        val unchanged = Compare.Version(key = key, comparison = Comparison.Greater, version = 0L)
        val write = Operation.Put(key = key, value = value)
        val done: Outcome<TxnResult, *> = opened.txn(Txn(compares = listOf(unchanged), success = listOf(write)))
        done.getOrNull()
    }

    private fun <T> on(block: suspend (StoreClient) -> T): T {
        val opened = checkNotNull(client) { "No store is open" }
        val running = checkNotNull(harness) { "No service runs" }
        return running.joined { block(opened) }
    }

    private companion object {
        private const val VALUE_BYTES: Int = 128
    }
}
