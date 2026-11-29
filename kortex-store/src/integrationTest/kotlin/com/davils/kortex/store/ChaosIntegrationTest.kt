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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.store

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.fixture.raft.Linearizability
import com.davils.kortex.store.fixture.Member
import com.davils.kortex.store.fixture.Mesh
import com.davils.kortex.store.fixture.Replicated
import com.davils.kortex.store.fixture.Ticks
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.ints.shouldBeGreaterThan
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.bytestring.encodeToByteString
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import com.davils.kortex.fixture.raft.Operation as Recorded

private const val SPEC_TIMEOUT: Long = 240_000L
private const val OPERATIONS: Int = 30
private const val KEYS: Int = 3
private const val TRANSFERS: Int = 3
private const val MIN_COMPLETED: Int = 30

private val patience = 30.seconds
private val answer = 5.seconds
private val pace = 15.milliseconds
private val settle = 400.milliseconds
private val names: List<String> = (1..3).map { number -> "chaos-$number" }

private suspend fun Member.written(key: String, value: String): Boolean {
    val done = withTimeoutOrNull(answer) { store.client.put(Key.of(key), value.encodeToByteString()) }
    return done?.getOrNull() != null
}

private suspend fun Member.read(key: String): Pair<Boolean, String?> {
    val done = withTimeoutOrNull(answer) { store.client.get(Key.of(key)) } ?: return false to null
    val found = done.getOrNull()
    val isRead = found != null || done is Outcome.Success
    val text = found?.run { value.toByteArray().decodeToString() }
    return isRead to text
}

private suspend fun Member.work(worker: Int, clock: Ticks, crashed: AtomicReference<Set<String>>): List<Recorded> {
    val history = mutableListOf<Recorded>()
    for (index in 0 until OPERATIONS) {
        if (name in crashed.load()) break
        val key = "key-${index % KEYS}"
        val isWrite = (index + worker) % 2 == 0
        val operation = Recorded(key = key, isWrite = isWrite, invoked = clock.tick())
        history += operation
        if (isWrite) {
            val value = "w$worker-$index"
            operation.value = value
            if (written(key, value)) operation.completed = clock.tick()
        }
        if (!isWrite) {
            val (isRead, value) = read(key)
            operation.value = value
            operation.isFailed = !isRead
            if (isRead) operation.completed = clock.tick()
        }
        delay(pace)
    }
    return history
}

private suspend fun Replicated.shake(members: List<Member>, crashed: AtomicReference<Set<String>>) {
    repeat(TRANSFERS) {
        val leader = withTimeout(patience) { leaderOf(members) }
        val target = members.first { member -> member != leader }
        leader.node.transfer(target.id)
        delay(settle)
    }
    val leader = withTimeout(patience) { leaderOf(members) }
    crashed.store(setOf(leader.name))
    leader.service.stop()
    val survivors = members.filter { member -> member != leader }
    withTimeout(patience) { leaderOf(survivors) }
}

class ChaosIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a store replicated on three services") {
        test("stays linearizable while its leadership moves and its leader crashes under load") {
            val replicated = Replicated(mesh = Mesh.of(names), names = names)
            replicated.withMembers { members ->
                withTimeout(patience) { replicated.leaderOf(members) }
                val clock = Ticks()
                val crashed = AtomicReference<Set<String>>(emptySet())
                val history = coroutineScope {
                    val workers = members.mapIndexed { worker, member ->
                        async { member.work(worker = worker, clock = clock, crashed = crashed) }
                    }
                    replicated.shake(members, crashed)
                    workers.awaitAll().flatten()
                }
                history.count { operation -> operation.completed != null } shouldBeGreaterThan MIN_COMPLETED
                Linearizability.check(history).shouldBeEmpty()
            }
        }
    }
})
