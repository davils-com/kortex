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

package com.davils.kortex.controlplane.internal.api

import com.davils.kortex.controlplane.ControlPlaneEvent
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.ORDERS
import com.davils.kortex.controlplane.fixture.PAYMENTS
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withCaches
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val PER_SERVICE: Int = 2

private suspend fun Parts.awaitKnown(count: Int) = awaitThat { instanceCache.snapshot.items.size == count }

class InstanceQuotaTest : FunSpec({
    context("the quota of the instances") {
        test("is used up for every service once the registry is full, and told again after there was room") {
            withCaches { parts ->
                val events = mutableListOf<String>()
                val quota = InstanceQuota(
                    cache = parts.instanceCache,
                    maxPerService = PER_SERVICE,
                    maxInstances = 2,
                    report = { event -> events += event.toString() },
                )
                quota.isExhausted(ORDERS) shouldBe false
                parts.instances.put(instanceOf(FIRST))
                parts.instances.put(instanceOf(SECOND, service = PAYMENTS))
                parts.awaitKnown(count = 2)
                repeat(2) { quota.isExhausted(ORDERS) shouldBe true }
                parts.instances.delete(name = SECOND, version = null)
                parts.awaitKnown(count = 1)
                quota.isExhausted(PAYMENTS) shouldBe false
                quota.isExhausted(ORDERS) shouldBe false
                parts.instances.put(instanceOf(SECOND))
                parts.awaitKnown(count = 2)
                quota.isExhausted(ORDERS) shouldBe true
                val reached = ControlPlaneEvent.InstanceLimitReached(service = ORDERS, limit = PER_SERVICE)
                events shouldBe List(size = 2) { reached.toString() }
            }
        }
    }
})
