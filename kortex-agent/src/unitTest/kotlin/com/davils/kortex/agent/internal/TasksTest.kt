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

package com.davils.kortex.agent.internal

import com.davils.kollect.core.meterRegistry
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.random.SecureEntropy
import com.davils.kortex.agent.fixture.FakeInstances
import com.davils.kortex.agent.fixture.withFakes
import com.davils.kortex.network.api.controlplane.client.ControlPlaneInstancesClient
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEndpoint
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstance
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceSpec
import com.davils.kortex.network.api.controlplane.model.ControlPlaneInstanceStatus
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.renewal.Renewal
import com.davils.kortex.network.enrollment.renewal.Validity
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeGreaterThanOrEqualTo
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val NAME: String = "0193f0a0-0000-7000-8000-000000000002"
private const val SPEC_TIMEOUT: Long = 60_000L

private val settle = 300.milliseconds

private fun testDispatcher(dispatcher: CoroutineDispatcher = Dispatchers.Default): CoroutineDispatcher = dispatcher

private fun describedAs(isReady: Boolean): ControlPlaneInstance = ControlPlaneInstance(
    metadata = ControlPlaneMetadata(name = NAME),
    spec = ControlPlaneInstanceSpec(service = "orders", version = "1.0.0", endpoint = ControlPlaneEndpoint(NAME)),
    status = ControlPlaneInstanceStatus(ready = isReady),
)

class TasksTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the tasks of an agent") {
        test("deregister without having begun, run until stopped and deregister after the heartbeats") {
            val fake = FakeInstances()
            val dispatcher = testDispatcher()
            withFakes(instances = fake) { api ->
                val registration = Registration(
                    client = ControlPlaneInstancesClient(api),
                    name = NAME,
                    describe = ::describedAs,
                    readiness = { true },
                    interval = 50.milliseconds,
                )
                val validity = { Validity(notBefore = Clock.System.now(), notAfter = Clock.System.now() + 1.hours) }
                val renewal = Renewal<String>(
                    renewing = { Outcome.Success("renewed") },
                    validity = validity,
                    rotate = { },
                    clock = Clock.System,
                    entropy = SecureEntropy,
                    report = RenewalReports(
                        events = null,
                        meters = meterRegistry(),
                        validity = validity,
                        clock = Clock.System,
                    ),
                )
                val refresh = BundleRefresh(
                    fetch = { Outcome.Failure(EnrollmentFailure.Unavailable) },
                    apply = { true },
                    interval = 1.hours,
                    entropy = SecureEntropy,
                )
                val tasks = Tasks(
                    registration = registration,
                    informers = emptyList(),
                    renewal = renewal,
                    refresh = refresh,
                )
                tasks.isSynced shouldBe true
                val unbegun = TimeSource.Monotonic.markNow()
                tasks.withdraw(limit = 10.seconds, settle = 1.hours)
                unbegun.elapsedNow() shouldBeLessThan 10.seconds
                fake.deletes shouldBe 0
                val scope = CoroutineScope(SupervisorJob() + dispatcher)
                tasks.begin(scope, dispatcher)
                withTimeout(10.seconds) {
                    while (!registration.isRegistered) delay(20.milliseconds)
                }
                val leaving = TimeSource.Monotonic.markNow()
                tasks.withdraw(limit = 10.seconds, settle = settle)
                leaving.elapsedNow() shouldBeGreaterThanOrEqualTo settle
                fake.stored?.run { status.terminating } shouldBe true
                registration.isRegistered shouldBe false
                tasks.stop()
                scope.cancel()
            }
        }
    }
})
