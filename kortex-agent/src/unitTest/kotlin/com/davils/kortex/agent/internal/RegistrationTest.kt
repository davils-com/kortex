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

package com.davils.kortex.agent.internal

import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthStatus
import com.davils.kortex.agent.AgentEvent
import com.davils.kortex.agent.fixture.FakeInstances
import com.davils.kortex.agent.fixture.withFakes
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceSpec
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneLocality
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val NAME: String = "0193f0a0-0000-7000-8000-000000000001"
private const val BUMPED: Long = 10L
private const val SPEC_TIMEOUT: Long = 60_000L

private val INTERVAL: Duration = 1.seconds
private const val LOST_AFTER: Int = 3
private const val LEAST: Double = 0.8
private const val MOST: Double = 1.2

private fun describedAs(isReady: Boolean): ControlPlaneInstance = ControlPlaneInstance(
    metadata = ControlPlaneMetadata(name = NAME),
    spec = ControlPlaneInstanceSpec(service = "orders", version = "1.0.0", endpoint = ControlPlaneEndpoint(NAME)),
    status = ControlPlaneInstanceStatus(ready = isReady),
)

class RegistrationTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the registration of an instance") {
        test("registers, beats, registers again when lost, catches up on a conflict and deregisters") {
            val fake = FakeInstances()
            val placings = mutableListOf<ControlPlaneLocality?>()
            withFakes(instances = fake) { api ->
                val readiness = MutableStateFlow(false)
                val breakage = MutableStateFlow(false)
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = {
                        check(!breakage.value) { "broken" }
                        readiness.value
                    },
                    interval = 50.milliseconds,
                    orders = Orders(placed = { locality -> placings += locality }),
                )
                registration.isRegistered shouldBe false
                registration.step()
                registration.isRegistered shouldBe true
                placings shouldBe listOf(null)
                registration.isReported shouldBe false
                registration.step()
                fake.heartbeats shouldBe 1
                fake.stored = null
                registration.step()
                registration.isRegistered shouldBe false
                registration.step()
                registration.isRegistered shouldBe true
                fake.bump(BUMPED)
                readiness.value = true
                registration.step()
                registration.isReported shouldBe null
                registration.step()
                registration.isReported shouldBe true
                checkNotNull(fake.stored).metadata.resourceVersion shouldBe BUMPED + 1
                breakage.value = true
                registration.step()
                registration.isReported shouldBe false
                fake.stored = null
                breakage.value = false
                registration.step()
                registration.isRegistered shouldBe false
                registration.step()
                registration.isRegistered shouldBe true
                registration.deregister()
                registration.isRegistered shouldBe false
                fake.deletes shouldBe 0
                checkNotNull(fake.stored).status.terminating shouldBe true
                fake.bump(BUMPED + 1)
                registration.step()
                registration.step()
                fake.stored = null
                registration.deregister()
                fake.stored shouldBe null
                fake.deletes shouldBe 0
                val running = launch { registration.run() }
                withTimeout(10.seconds) {
                    while (!registration.isRegistered) delay(20.milliseconds)
                }
                running.cancel()
            }
        }

        test("follows the control plane to another cell and region with the answer to a heartbeat") {
            val fake = FakeInstances()
            val placings = mutableListOf<ControlPlaneLocality?>()
            withFakes(instances = fake) { api ->
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = { true },
                    interval = 50.milliseconds,
                    orders = Orders(placed = { locality -> placings += locality }),
                )
                registration.step()
                val renamed = ControlPlaneLocality(cell = "eu-1", region = "eu")
                fake.locality = renamed
                registration.step()
                fake.puts shouldBe 1
                placings shouldBe listOf(null, renamed)
            }
        }

        test("leaves as terminating although the control plane changed the instance in the meantime") {
            val fake = FakeInstances()
            withFakes(instances = fake) { api ->
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = { true },
                    interval = 50.milliseconds,
                )
                registration.step()
                fake.bump(BUMPED)
                registration.deregister()
                fake.deletes shouldBe 0
                checkNotNull(fake.stored).status.terminating shouldBe true
                registration.step()
                registration.step()
                fake.isUnavailable = true
                registration.deregister()
                fake.deletes shouldBe 1
            }
        }

        test("follows an order to drain exactly once, whether a heartbeat or a write answers with it") {
            listOf(true, false).forEach { isReady ->
                val fake = FakeInstances()
                withFakes(instances = fake) { api ->
                    val seen = mutableListOf<String>()
                    val readiness = MutableStateFlow(true)
                    val registration = Registration(
                        client = ControlPlaneInstancesClient(api),
                        name = NAME,
                        describe = ::describedAs,
                        readiness = { readiness.value },
                        interval = INTERVAL,
                        report = { event -> seen += event.toString() },
                        orders = Orders(drained = { seen += "drained" }),
                    )
                    registration.step()
                    registration.step()
                    seen shouldBe emptyList()
                    fake.isDraining = true
                    readiness.value = isReady
                    repeat(2) { registration.step() }
                    seen shouldBe listOf("DrainOrdered($NAME)", "drained")
                }
            }
        }

        test("tries again soon after a missed heartbeat, but only until the instance counts as lost") {
            val fake = FakeInstances()
            withFakes(instances = fake) { api ->
                val time = TestTimeSource()
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = { true },
                    interval = INTERVAL,
                    entropy = { 0L },
                    timeSource = time,
                )
                val usual = INTERVAL * LEAST
                registration.tried()
                registration.pause() shouldBe usual
                fake.isUnavailable = true
                time += INTERVAL
                registration.tried()
                (registration.pause() < usual / 2) shouldBe true
                time += INTERVAL
                time += INTERVAL * 2
                registration.pause() shouldBe usual
                fake.isUnavailable = false
                registration.tried()
                registration.pause() shouldBe usual
            }
        }

        test("reports a refusal with its status and code once and keeps an instance the mesh never took unready") {
            val fake = FakeInstances()
            withFakes(instances = fake) { api ->
                val time = TestTimeSource()
                val seen = mutableListOf<AgentEvent>()
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = { true },
                    interval = INTERVAL,
                    timeSource = time,
                    report = { event -> seen += event },
                )
                registration.admission() shouldBe Health.Up
                fake.isZoneUnknown = true
                repeat(2) { registration.tried() }
                seen.map(AgentEvent::toString) shouldBe listOf("RegistrationRefused($NAME, status=400, code=invalid)")
                registration.admission().status shouldBe HealthStatus.Down
                time += INTERVAL * LOST_AFTER
                registration.noticed()
                seen.last().toString() shouldBe "RegistrationLost($NAME)"
                time += 5.minutes
                registration.tried()
                seen.count { event -> event is AgentEvent.RegistrationRefused } shouldBe 2
                fake.isZoneUnknown = false
                registration.tried()
                registration.admission() shouldBe Health.Up
                registration.noticed()
                seen.last().toString() shouldBe "RegistrationRestored($NAME)"
                fake.isUnavailable = true
                registration.tried()
                seen.last().toString() shouldBe "RegistrationRefused($NAME, status=403, code=denied)"
                registration.admission() shouldBe Health.Up
            }
        }

        test("reports a deregistration that failed and no other") {
            val fake = FakeInstances()
            withFakes(instances = fake) { api ->
                val seen = mutableListOf<String>()
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = { true },
                    interval = INTERVAL,
                    report = { event -> seen += event.toString() },
                )
                registration.step()
                registration.leave(INTERVAL)
                seen shouldBe emptyList()
                fake.isZoneUnknown = true
                fake.isUndeletable = true
                registration.leave(INTERVAL)
                seen shouldBe listOf("DeregistrationFailed($NAME)")
                registration.leave(Duration.ZERO)
                seen shouldBe List(size = 2) { "DeregistrationFailed($NAME)" }
            }
        }

        test("reports when the control plane stops confirming the instance and when it confirms it again") {
            val fake = FakeInstances()
            withFakes(instances = fake) { api ->
                val time = TestTimeSource()
                val seen = mutableListOf<AgentEvent>()
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = { true },
                    interval = INTERVAL,
                    entropy = { 0L },
                    timeSource = time,
                    report = { event -> seen += event },
                )
                registration.health().status shouldBe HealthStatus.Degraded
                registration.admission() shouldBe Health.Up
                registration.noticed()
                registration.step()
                registration.admission() shouldBe Health.Up
                registration.isConfirmed shouldBe true
                registration.health() shouldBe Health.Up
                time += INTERVAL * 2
                registration.noticed()
                seen shouldBe emptyList()
                time += INTERVAL * 2
                registration.noticed()
                registration.noticed()
                seen.single().toString() shouldBe "RegistrationLost($NAME)"
                registration.step()
                registration.noticed()
                seen.last().toString() shouldBe "RegistrationRestored($NAME)"
                (seen.last() as AgentEvent.RegistrationRestored).instance shouldBe NAME
                (seen.first() as AgentEvent.RegistrationLost).instance shouldBe NAME
                (registration.pause() in INTERVAL * LEAST..INTERVAL * MOST) shouldBe true
            }
        }
    }
})
