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

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.MeasureUnit
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kortex.agent.AgentEvent
import com.davils.kortex.network.enrollment.EnrollmentFailure
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.DurationUnit

private const val RENEWALS: String = "kortex.agent.certificate.renewals"
private const val REMAINING: String = "kortex.agent.certificate.remaining"
private const val OUTCOME: String = "outcome"
private const val RENEWED: String = "renewed"
private const val FAILED: String = "failed"

internal class RenewalReport(events: EventBus?, meters: MeterRegistry, validity: () -> Validity, clock: Clock) {
    private val emitter: Emitter<AgentEvent> = Emitter(events, AgentEvent.TOPIC)
    private val renewals: Family<Counter>

    init {
        val declared = meters.counter(RENEWALS) {
            description = "The renewals of the certificate of the service on the mesh by how they ended."
            labelKeys(OUTCOME)
        }
        renewals = declared.family
        meters.observedGauge(REMAINING, configure = {
            unit = MeasureUnit.SECONDS
            description = "The time the certificate of the service on the mesh has left."
        }) {
            val remaining = validity().notAfter - clock.now()
            observe(remaining.toDouble(DurationUnit.SECONDS).coerceAtLeast(0.0))
        }
    }

    fun renewed(validity: Validity) {
        renewals.with(RENEWED).increment()
        emitter.emit { AgentEvent.CertificateRenewed(validity.notAfter) }
    }

    fun failed(failure: EnrollmentFailure, attempt: Int, remaining: Duration) {
        renewals.with(FAILED).increment()
        emitter.emit {
            AgentEvent.CertificateRenewalFailed(
                failure = failure,
                attempt = attempt,
                remaining = remaining,
            )
        }
    }

    fun expired(validity: Validity) {
        emitter.emit { AgentEvent.CertificateExpired(validity.notAfter) }
    }
}
