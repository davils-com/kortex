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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.postgres

import com.davils.kaddon.core.HostBuilder
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.postgres.fixture.Servers
import com.davils.kortex.addon.postgres.fixture.Tenure
import com.davils.kortex.addon.postgres.fixture.TestDatabase
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.CoordinationNames
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.fixture.server.PostgresServer
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.credentials.CredentialsProvider
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.outbox.Publisher
import com.davils.krypt.core.SecretText
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds

private const val KEY: String = "job.1"
private val ttl: Duration = 3.seconds
private val patience: Duration = 40.seconds

private fun PostgresBuilder.coordinating() {
    migrations { mode = MigrationMode.Migrate }
    coordination()
}

private suspend fun <R> coordinated(tested: TestDatabase, block: suspend (Coordination) -> R): R {
    val prepared = tested.prepared(tested.model())
    val witness = ServiceWitness()
    val hosted: HostBuilder.() -> Unit = {
        witness.installIn(this)
        tested.install(this, prepared) { coordinating() }
    }
    return withTestService(configure = { kaddon(hosted) }) {
        withTimeout(patience) { block(witness.coordination()) }
    }
}

private suspend fun led(scope: CoroutineScope, coordination: Coordination, holder: String): Pair<Fence, () -> Unit> {
    val current = MutableStateFlow<Leadership>(Leadership.Following)
    val campaign = scope.launch {
        coordination.campaign(lease = Tenure.LEASE, holder = holder, ttl = ttl).collect { found ->
            current.value = found
        }
    }
    val leading = current.filterIsInstance<Leadership.Leading>().first()
    return leading.fence to { campaign.cancel() }
}

class CoordinationTest : FunSpec({
    context("the coordination in the database") {
        test("has one leader, hands over with a higher fence and refuses the old one") {
            val tested = TestDatabase(Servers.shared())
            coordinated(tested) { first ->
                coordinated(tested) { second ->
                    coroutineScope {
                        val scope = this
                        val (fence, resign) = led(scope = scope, coordination = first, holder = "a")
                        val waiting = async { led(scope = scope, coordination = second, holder = "b") }
                        val old = Tenure(first, fence)
                        old.claim(KEY) shouldBe Claim.CLAIMED
                        old.save(key = KEY, value = "ran") shouldBe Unit
                        waiting.isCompleted shouldBe false
                        resign()
                        val (next, end) = waiting.await()
                        next.token shouldBeGreaterThan fence.token
                        val successor = Tenure(second, next)
                        successor.load(KEY) shouldBe "ran"
                        successor.claim(KEY) shouldBe Claim.TAKEN
                        val late = listOf(old.claim("job.2"), old.save(key = KEY, value = "late"), old.remove(KEY))
                        late.toSet() shouldBe setOf(CoordinationFailure.Fenced)
                        successor.remove(KEY) shouldBe Unit
                        successor.load(KEY) shouldBe null
                        end()
                    }
                }
            }
        }

        test("refuses invalid names and more records and claims than a service keeps") {
            val tested = TestDatabase(Servers.shared())
            coordinated(tested) { coordination ->
                coroutineScope {
                    val (fence, end) = led(scope = this, coordination = coordination, holder = "a")
                    val tenure = Tenure(coordination, fence)
                    val refused = listOf(
                        coordination.remove(lease = "A", fence = fence, key = KEY).failureOrNull(),
                        tenure.claim(key = KEY, retention = 31.days),
                        tenure.load("../$KEY"),
                        tenure.save(key = KEY, value = "\u0000"),
                        tenure.remove(""),
                        tenure.claim("../$KEY"),
                        tenure.save(key = "", value = "x"),
                        tenure.save(key = KEY, value = "x".repeat(CoordinationNames.MAX_VALUE_LENGTH + 1)),
                    )
                    refused.toSet() shouldBe setOf(CoordinationFailure.Invalid)
                    val database = tested.account.database
                    val service = "test-service"
                    val lease = Tenure.LEASE
                    tested.server.execute(
                        "insert into kortex_coordination.record select '$service', '$lease', 'r' || n, 1, 'x' " +
                            "from generate_series(1, ${CoordinationNames.MAX_RECORDS}) as n",
                        database,
                    )
                    tested.server.execute(
                        "insert into kortex_coordination.claim select '$service', '$lease', 'c' || n, 1, " +
                            "now() + interval '1 hour' from generate_series(1, ${CoordinationNames.MAX_CLAIMS}) as n",
                        database,
                    )
                    tenure.save(key = KEY, value = "y") shouldBe CoordinationFailure.Invalid
                    tenure.save(key = "r1", value = "y") shouldBe Unit
                    tenure.claim(KEY) shouldBe CoordinationFailure.Unavailable
                    tenure.claim("c1") shouldBe Claim.TAKEN
                    end()
                }
            }
        }

        test("ends the leadership when the database fails it, and refuses an invalid campaign") {
            val tested = TestDatabase(Servers.shared())
            coordinated(tested) { coordination ->
                val invalid = coordination.campaign(lease = "A", holder = "a", ttl = ttl)
                shouldThrow<IllegalArgumentException> { invalid.first() }
                coroutineScope {
                    val campaign = coordination.campaign(lease = Tenure.LEASE, holder = "a", ttl = ttl)
                    val leading = CompletableDeferred<Fence>()
                    val lost = async {
                        val seen = campaign.onEach { found ->
                            if (found is Leadership.Leading) leading.complete(found.fence)
                        }
                        val led = seen.dropWhile { found -> found == Leadership.Following }
                        led.first { found -> found == Leadership.Following }
                    }
                    val tenure = Tenure(coordination, leading.await())
                    tested.server.execute(
                        statement = "drop schema kortex_coordination cascade",
                        database = tested.account.database,
                    )
                    tenure.load(KEY) shouldBe CoordinationFailure.Unavailable
                    tenure.claim(KEY) shouldBe CoordinationFailure.Unavailable
                    lost.await() shouldBe Leadership.Following
                }
            }
        }

        test("serves another account of the service as well, together with the outbox") {
            val tested = TestDatabase(Servers.shared())
            val late = "late_${tested.account.user}"
            tested.server.execute("create role $late login password '${tested.account.phrase}'")
            listOf(tested.account.user, late, tested.account.user).forEach { user ->
                val model = PostgresModel(
                    applicationName = "kortex",
                    endpoint = tested.endpoint,
                    credentials = PostgresCredentialsModel(user = user, passwordFile = TestDatabase.SERVICE),
                    owner = tested.owner,
                    tls = tested.tls,
                )
                val prepared = tested.prepared(model)
                val witness = ServiceWitness()
                val hosted: HostBuilder.() -> Unit = {
                    witness.installIn(this)
                    tested.install(this, prepared) {
                        coordinating()
                        outbox { publisher = Publisher { } }
                    }
                }
                withTestService(configure = { kaddon(hosted) }) {
                    val loaded = witness.coordination().load(lease = Tenure.LEASE, key = KEY)
                    loaded.failureOrNull() shouldBe null
                    witness.health("postgres").status shouldBe HealthStatus.Up
                }
            }
        }

        test("refuses the start when the owner cannot grant its use") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            refusalOf {
                tested.install(this, prepared) {
                    coordinating()
                    val phrase = SecretText.of(tested.account.phrase)
                    val owner = CredentialsProvider.of(tested.account.owner, phrase)
                    owner(credentials = owner, grantee = Identifier("absent"))
                }
            } shouldContain "The owner cannot grant the use of the coordination"
        }

        test("works without an owner of its own") {
            val tested = TestDatabase(Servers.shared())
            val model = PostgresModel(
                applicationName = "kortex",
                endpoint = tested.endpoint,
                credentials = tested.owner,
                tls = tested.tls,
                isConnectedOnStart = false,
            )
            val prepared = tested.prepared(model)
            val witness = ServiceWitness()
            val hosted: HostBuilder.() -> Unit = {
                witness.installIn(this)
                tested.install(this, prepared) { coordinating() }
            }
            withTestService(configure = { kaddon(hosted) }) {
                val loaded = witness.coordination().load(lease = Tenure.LEASE, key = KEY)
                loaded.getOrNull() shouldBe null
                witness.health("postgres").status shouldBe HealthStatus.Up
            }
        }

        test("needs synchronous standbys unless asynchronous ones are allowed") {
            PostgresServer.start(TestPki.create()).use { server ->
                val tested = TestDatabase(server)
                val prepared = tested.prepared(tested.model())
                server.follow()
                refusalOf { tested.install(this, prepared) { coordinating() } } shouldContain
                    "The coordination needs synchronous standbys"
                val allowed: PostgresBuilder.() -> Unit = {
                    migrations { mode = MigrationMode.Migrate }
                    coordination { isAsynchronousAllowed = true }
                }
                withTestService(configure = { kaddon { tested.install(this, prepared, allowed) } }) { service ->
                    service.addon(Postgres)?.toString() shouldContain "PostgresSession"
                }
            }
        }
    }
})
