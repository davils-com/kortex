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

import com.davils.kollect.core.MeterRegistry
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.agent.AgentEvent
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.renewal.RenewalMeters
import com.davils.kortex.network.enrollment.renewal.RenewalReport
import com.davils.kortex.network.enrollment.renewal.Validity
import kotlin.time.Clock
import kotlin.time.Duration

private const val PREFIX: String = "kortex.agent"

internal class RenewalReports(
    events: EventBus?,
    meters: MeterRegistry,
    validity: () -> Validity,
    clock: Clock,
) : RenewalReport {
    private val emitter: Emitter<AgentEvent> = Emitter(events, AgentEvent.TOPIC)
    private val counted: RenewalMeters = RenewalMeters(
        prefix = PREFIX,
        meters = meters,
        clock = clock,
        validity = validity,
    )

    override fun renewed(validity: Validity) {
        counted.renewed()
        emitter.emit { AgentEvent.CertificateRenewed(validity.notAfter) }
    }

    override fun failed(failure: EnrollmentFailure, attempt: Int, remaining: Duration) {
        counted.failed()
        emitter.emit {
            AgentEvent.CertificateRenewalFailed(
                failure = failure,
                attempt = attempt,
                remaining = remaining,
            )
        }
    }

    override fun expired(validity: Validity) {
        emitter.emit { AgentEvent.CertificateExpired(validity.notAfter) }
    }
}
