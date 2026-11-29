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

package com.davils.kortex.store

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.store.fixture.Member
import com.davils.kortex.store.fixture.Mesh
import com.davils.kortex.store.fixture.Replicated
import com.davils.kortex.store.fixture.value
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 180_000L
private const val REGION: String = "region"
private const val SESSION: String = "session"
private const val OPEN: String = "open"

private val patience = 30.seconds
private val expiry = 3.seconds
private val three: List<String> = (1..3).map { number -> "store-$number" }
private val five: List<String> = (1..5).map { number -> "store-$number" }

private suspend fun Member.text(key: String): String? {
    val found = store.client.get(Key.of(key))
    found.failureOrNull() shouldBe null
    val value = found.getOrNull() ?: return null
    return value.value.toByteArray().decodeToString()
}

private suspend fun Member.write(key: String, value: String) {
    store.client.put(Key.of(key), value.encodeToByteString()).value()
}

private suspend fun Replicated.survives(members: List<Member>, losses: Int) {
    val first = withTimeout(patience) { leaderOf(members) }
    val writer = members.first { member -> member != first }
    writer.write(key = REGION, value = "eu")
    members.forEach { member -> member.text(REGION) shouldBe "eu" }
    val others = members.filter { member -> member != first && member != writer }
    val lost = listOf(first) + others.take(losses - 1)
    lost.forEach { member -> member.service.stop() }
    val survivors = members - lost.toSet()
    withTimeout(patience) { leaderOf(survivors) }
    survivors.last().write(key = REGION, value = "us")
    survivors.forEach { member -> member.text(REGION) shouldBe "us" }
}

class ReplicatedStoreIntegrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("a store replicated on the mesh") {
        test("takes writes on every one of three services and keeps them when its leader is lost") {
            val replicated = Replicated(mesh = Mesh.of(three), names = three)
            replicated.withMembers { members -> replicated.survives(members, losses = 1) }
        }

        test("keeps its writes on five services when two of them are lost") {
            val replicated = Replicated(mesh = Mesh.of(five), names = five)
            replicated.withMembers { members -> replicated.survives(members, losses = 2) }
        }

        test("ends a lease nobody keeps alive on every service") {
            val replicated = Replicated(mesh = Mesh.of(three), names = three)
            replicated.withMembers { members ->
                withTimeout(patience) { replicated.leaderOf(members) }
                val client = members.first().store.client
                val lease = client.grant(Limits.MIN_LEASE_TTL).value()
                client.put(Key.of(SESSION), OPEN.encodeToByteString(), lease = lease.id).value()
                members.forEach { member -> member.text(SESSION) shouldBe OPEN }
                delay(expiry)
                members.forEach { member -> member.text(SESSION) shouldBe null }
            }
        }
    }
})
