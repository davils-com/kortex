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

package com.davils.kortex.addon.redis

import com.davils.kaddon.core.HostBuilder
import com.davils.kheck.core.sink.custom.sink
import com.davils.kheck.testing.CapturingSink
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.redis.fixture.Servers
import com.davils.kortex.addon.redis.fixture.TestRedis
import com.davils.kortex.addon.redis.fixture.echoed
import com.davils.kortex.core.logging.Logging
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.fixture.server.RedisServer
import com.davils.kortex.testing.withTestService
import com.davils.kredis.cache.Namespace
import com.davils.kredis.commands.Strings
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.command.Key
import com.davils.kredis.core.command.Value
import com.davils.kredis.patterns.idempotency.OnceResult
import com.davils.kredis.patterns.ratelimit.RateDecision
import com.davils.kredis.patterns.ratelimit.RateLimit
import com.davils.kredis.pubsub.Publishing
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val patience: Duration = 20.seconds

private suspend fun ServiceWitness.status(): HealthStatus = health("redis").status

private fun CapturingSink.reached(): Set<String> {
    val events = records.filter { record -> record.message == "The service reached Redis" }
    return events.map { record -> "${record.fields["server"]}".trim('"') }.toSet()
}

class RedisStartTest : FunSpec({
    context("the addon Redis on a single server") {
        test("runs commands over verified TLS and closes when the service stops") {
            val tested = TestRedis(Servers.shared())
            val prepared = tested.prepared(tested.model(isWhole = true))
            val witness = ServiceWitness()
            val hosted: HostBuilder.() -> Unit = {
                witness.installIn(this)
                tested.install(this, prepared)
            }
            val session = withTestService(configure = { kaddon(hosted) }) { service ->
                val found = checkNotNull(service.addon(Redis))
                found.commands.echoed("start") shouldBe "value of start"
                witness.status() shouldBe HealthStatus.Up
                found.toString() shouldContain "caches=[products], hasPubSub=true"
                found
            }
            session.commands.echoed("late") shouldBe null
        }

        test("offers the caches, the subscriptions and the patterns") {
            val tested = TestRedis(Servers.shared())
            val prepared = tested.prepared(tested.model(isWhole = true))
            withTestService(configure = { kaddon { tested.install(this, prepared) } }) { service ->
                val session = checkNotNull(service.addon(Redis))
                val cache = session.cache(TestRedis.CACHE)
                val key = Namespace.of("names", Codecs.utf8).key("1")
                cache.put(key = key, value = "book", lifetime = 1.minutes).getOrNull() shouldBe Unit
                cache.get(key).getOrNull() shouldBe "book"
                shouldThrow<IllegalArgumentException> { session.cache("absent") }
                val locks = session.locks()
                locks.withLock("report") { "done" }.getOrNull() shouldBe "done"
                val limiter = session.rateLimiter(RateLimit.TokenBucket(permits = 1, period = 1.minutes))
                val decisions = List(2) { limiter.acquire("client").getOrNull() }
                decisions.first().shouldBeInstanceOf<RateDecision.Allowed>()
                decisions.last().shouldBeInstanceOf<RateDecision.Denied>()
                val store = session.idempotency()
                val answers = listOf("paid", "again").map { text ->
                    val once = store.once("request") { Value.of(text) }
                    once.getOrNull()
                }
                answers.first().shouldBeInstanceOf<OnceResult.Computed>()
                answers.last().shouldBeInstanceOf<OnceResult.Replayed>()
                val queue = session.queue(Codecs.utf8) {
                    name = "orders"
                    consumer = "a"
                }
                coroutineScope {
                    val delivery = async { queue.consume().first() }
                    queue.enqueue("order 1").getOrNull() shouldNotBe null
                    val arrived = delivery.await()
                    queue.acknowledge(arrived).getOrNull() shouldBe true
                }
                val channel = Key.of("payments")
                val pubSub = checkNotNull(session.pubSub)
                coroutineScope {
                    val heard = async { pubSub.subscribe(listOf(channel)).first() }
                    eventually(patience) {
                        session.commands.execute(Publishing.publish(channel, Value.of("paid")))
                        heard.isCompleted shouldBe true
                    }
                    heard.await().payload shouldBe Value.of("paid")
                }
            }
        }

        test("refuses a wrong password and a foreign server without telling a secret") {
            val tested = TestRedis(Servers.shared())
            tested.materials.secret(name = TestRedis.SERVICE, text = "another-phrase")
            val wrong = tested.prepared(tested.model())
            val refused = refusalOf { tested.install(this, wrong) }
            refused shouldContain "Redis could not be reached"
            refused shouldNotContain "another-phrase"
            tested.materials.anchor(TestRedis.ANCHOR, TestPki.create().anchor)
            val foreign = tested.prepared(tested.model())
            refusalOf { tested.install(this, foreign) } shouldContain "Redis could not be reached"
        }

        test("serves next to a second Redis, and logs which one it reached") {
            val tested = TestRedis(Servers.shared())
            val prepared = tested.prepared(tested.model())
            val sink = CapturingSink()
            val hosted: HostBuilder.() -> Unit = {
                install(Logging) { kheck { sink("memory", sink) } }
                tested.install(this, prepared)
                tested.install(this, prepared, addon = redis("sessions"))
            }
            withTestService(configure = { kaddon(hosted) }) { service ->
                val sessions = checkNotNull(service.addon(redis("sessions")))
                sessions.commands.echoed("second") shouldBe "value of second"
                eventually(patience) { sink.reached() shouldBe setOf("redis", "redis-sessions") }
            }
        }

        test("starts without Redis when that is allowed, and is healthy as long as it is there") {
            RedisServer.start(TestPki.create()).use { server ->
                val tested = TestRedis(server)
                val prepared = tested.prepared(tested.model(isWhole = true))
                val witness = ServiceWitness()
                val hosted: HostBuilder.() -> Unit = {
                    witness.installIn(this)
                    tested.install(this, prepared) {
                        isConnectedOnStart = false
                        rotation = null
                    }
                }
                server.repass("changed")
                withTestService(configure = { kaddon(hosted) }) { service ->
                    witness.status() shouldBe HealthStatus.Down
                    tested.materials.secret(name = TestRedis.SERVICE, text = "changed")
                    eventually(patience) { witness.status() shouldBe HealthStatus.Up }
                    val commands = checkNotNull(service.addon(Redis)).commands
                    commands.execute(Strings.get(Key.of("absent"))).getOrNull() shouldBe null
                    server.close()
                    eventually(patience) {
                        commands.echoed("gone") shouldBe null
                        witness.status() shouldBe HealthStatus.Down
                    }
                }
            }
        }
    }
})
