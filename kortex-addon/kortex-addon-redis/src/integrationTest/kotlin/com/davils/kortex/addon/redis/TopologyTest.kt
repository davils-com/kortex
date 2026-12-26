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
import com.davils.kollect.core.health.HealthStatus
import com.davils.kortex.addon.redis.fixture.TestRedis
import com.davils.kortex.addon.redis.fixture.echoed
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.server.RedisServer
import com.davils.kortex.testing.withTestService
import com.davils.kredis.core.codec.Codecs
import com.davils.kredis.core.endpoint.ServerAddress
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val KEYS: Int = 20
private val patience: Duration = 30.seconds

private suspend fun ServiceWitness.status(): HealthStatus = health("redis").status

class TopologyTest : FunSpec({
    context("a cluster") {
        test("takes keys of every node") {
            RedisServer.cluster(TestPki.create()).use { server ->
                val tested = TestRedis(server)
                val prepared = tested.prepared(tested.model(RedisTopology.Cluster))
                val witness = ServiceWitness()
                val hosted: HostBuilder.() -> Unit = {
                    witness.installIn(this)
                    tested.install(this, prepared) { cluster { addressMap(tested::mapping) } }
                }
                withTestService(configure = { kaddon(hosted) }) { service ->
                    val session = checkNotNull(service.addon(Redis))
                    val names = List(KEYS) { number -> "key-$number" }
                    names.map { name -> session.commands.echoed(name) } shouldBe names.map { name -> "value of $name" }
                    session.cluster shouldNotBe null
                    session.toString() shouldContain "hasPubSub=false"
                    witness.status() shouldBe HealthStatus.Up
                    shouldThrow<IllegalStateException> { session.queue(Codecs.utf8) { name = "orders" } }
                }
            }
        }
    }

    context("a primary behind Sentinel") {
        test("is followed when the sentinels promote another one") {
            RedisServer.sentinel(TestPki.create()).use { server ->
                val tested = TestRedis(server)
                val watching = server.mapped(RedisServer.SENTINEL_PORT)
                val prepared = tested.prepared(tested.model(topology = RedisTopology.Sentinel, at = watching))
                val seen = mutableSetOf<ServerAddress>()
                val hosted: HostBuilder.() -> Unit = {
                    tested.install(this, prepared) {
                        sentinel {
                            addressMap(tested::mapping)
                            acceptAddress { address -> seen.add(address) || true }
                        }
                    }
                }
                withTestService(configure = { kaddon(hosted) }) { service ->
                    val session = checkNotNull(service.addon(Redis))
                    session.commands.echoed("before") shouldBe "value of before"
                    val command = "sentinel get-master-addr-by-name mymaster"
                    val previous = server.execute(command = command, at = RedisServer.SENTINEL_PORT)
                    server.execute(command = "sentinel failover mymaster", at = RedisServer.SENTINEL_PORT)
                    eventually(patience) {
                        server.execute(command = command, at = RedisServer.SENTINEL_PORT) shouldNotBe previous
                    }
                    eventually(patience) { session.commands.echoed("after") shouldBe "value of after" }
                    session.sentinel shouldNotBe null
                    seen.isEmpty() shouldBe false
                }
            }
        }
    }
})
