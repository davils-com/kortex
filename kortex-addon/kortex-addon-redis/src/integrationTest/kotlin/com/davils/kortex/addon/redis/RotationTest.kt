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
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val patience: Duration = 30.seconds

private suspend fun ServiceWitness.status(): HealthStatus = health("redis").status

class RotationTest : FunSpec({
    context("a running service") {
        test("takes over a new password and a new authority and survives broken material") {
            RedisServer.start(TestPki.create()).use { server ->
                val tested = TestRedis(server)
                val prepared = tested.prepared(tested.model(rotationInterval = 1.seconds))
                val witness = ServiceWitness()
                val hosted: HostBuilder.() -> Unit = {
                    witness.installIn(this)
                    tested.install(this, prepared)
                }
                withTestService(configure = { kaddon(hosted) }) { service ->
                    val commands = checkNotNull(service.addon(Redis)).commands
                    val other = TestPki.create()
                    server.repass("fresh-phrase")
                    server.identify(other.server())
                    tested.materials.secret(name = TestRedis.SERVICE, text = "fresh-phrase")
                    tested.materials.remove(TestRedis.ANCHOR)
                    eventually(patience) { witness.status() shouldBe HealthStatus.Degraded }
                    tested.materials.anchor(TestRedis.ANCHOR, other.anchor)
                    eventually(patience) { witness.status() shouldBe HealthStatus.Up }
                    server.execute("client kill type normal skipme yes")
                    eventually(patience) { commands.echoed("rotated") shouldBe "value of rotated" }
                    tested.materials.remove(TestRedis.ANCHOR)
                    eventually(patience) { witness.status() shouldBe HealthStatus.Degraded }
                    commands.echoed("kept") shouldBe "value of kept"
                    tested.materials.anchor(TestRedis.ANCHOR, other.anchor)
                    eventually(patience) { witness.status() shouldBe HealthStatus.Up }
                }
            }
        }
    }
})
