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

package com.davils.kortex.network.client.internal

import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.ktor.client.engine.java.Java
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

private const val CALLS: Int = 16

private suspend fun <T> together(
    calls: Int,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    call: () -> T,
): List<T> = withContext(dispatcher) {
    val ready = CountDownLatch(calls)
    val running = List(calls) {
        async {
            ready.countDown()
            ready.await()
            call()
        }
    }
    running.awaitAll()
}

class MeshEnginesTest : FunSpec({
    test("calls that give up the same engine at once share one new engine") {
        val pki = TestPki.create()
        val context = pki.meshClient(service = "orders", peer = "payments")
        val created = AtomicInteger()
        val engines = MeshEngines(context) {
            created.incrementAndGet()
            Java.create()
        }
        val known = engines.engine()

        val replaced = together(CALLS) {
            engines.replace(known)
            engines.engine()
        }

        created.get() shouldBe 2
        replaced.forEach { engine -> engine shouldBeSameInstanceAs replaced.first() }
        replaced.first().generation shouldBe known.generation + 1
        engines.close()
    }
})
