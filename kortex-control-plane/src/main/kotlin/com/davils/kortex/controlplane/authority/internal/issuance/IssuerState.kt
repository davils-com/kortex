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

package com.davils.kortex.controlplane.authority.internal.issuance

import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.ReasonCode
import com.davils.kollect.core.meter.MeasureUnit
import com.davils.krypt.x509.Certificate
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.DurationUnit

private const val REMAINING: String = "kortex.authority.issuer.remaining"

internal class IssuerState(
    meters: MeterRegistry,
    private val certificate: Certificate,
    private val validity: Duration,
    private val clock: Clock,
) {
    @Volatile
    private var isSigning: Boolean = true

    private val remaining: Duration get() = certificate.notAfter - clock.now()

    val health: Health
        get() = Health.Up.takeIf { isSigning && remaining > validity } ?: Health.degraded(ReasonCode.Reported)

    init {
        meters.observedGauge(REMAINING, configure = {
            unit = MeasureUnit.SECONDS
            description = "The time the certificate the authority issues with has left."
        }) {
            observe(remaining.toDouble(DurationUnit.SECONDS).coerceAtLeast(0.0))
        }
    }

    fun signed(isDone: Boolean) {
        isSigning = isDone
    }
}
