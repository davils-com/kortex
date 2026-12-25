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

package com.davils.kortex.controlplane

import com.davils.konfetti.core.eventBus
import com.davils.kortex.controlplane.authority.AuthorityEvent
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.controlplane.internal.reportOf
import com.davils.krypt.spiffe.TrustDomain
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import com.davils.kortex.controlplane.authority.internal.reportOf as authorityReportOf

private const val OPERATOR: String = "spiffe://prod.example/service/operator"

class OrdersOnRecordTest : FunSpec({
    context("an order that is given while the service ends") {
        test("is logged directly once the event bus takes no more events") {
            val scope = CoroutineScope(Job())
            val bus = eventBus(scope)
            val logs = Logs()
            val ordered = ControlPlaneEvent.DrainOrdered(instance = "payment-1", service = "payment", by = OPERATOR)
            val subject = TrustDomain.of("prod.example").idOf("service", "payment")
            val token = AuthorityEvent.JoinTokenCreated(id = "0011", subject = subject, by = OPERATOR)
            reportOf(bus, logs)(ordered)
            authorityReportOf(bus, logs)(token)
            logs.entries.size shouldBe 0
            val _ = bus.close()
            reportOf(bus, logs)(ordered)
            authorityReportOf(bus, logs)(token)
            logs.entries.size shouldBe 2
            scope.cancel()
        }
    }
})
