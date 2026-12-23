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

package com.davils.kortex.network.enrollment.renewal

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.MeasureUnit
import com.davils.kore.core.annotation.DavilsInternal
import kotlin.time.Clock
import kotlin.time.DurationUnit

private const val RENEWALS: String = "certificate.renewals"
private const val REMAINING: String = "certificate.remaining"
private const val OUTCOME: String = "outcome"
private const val RENEWED: String = "renewed"
private const val FAILED: String = "failed"

/**
 * The meters of a [Renewal], for the modules of Kortex that renew a certificate: `certificate.renewals` by how they
 * ended and `certificate.remaining` in seconds, below the prefix of the module. Thread-safe.
 *
 * @param prefix the prefix of the names, such as `kortex.agent`.
 * @param meters the registry.
 * @param clock the time.
 * @param validity the validity of the current certificate.
 * @since 1.0.0
 */
@DavilsInternal
public class RenewalMeters(prefix: String, meters: MeterRegistry, clock: Clock, validity: () -> Validity) {
    private val renewals: Family<Counter>

    init {
        val declared = meters.counter("$prefix.$RENEWALS") {
            description = "The renewals of the certificate of the service on the mesh by how they ended."
            labelKeys(OUTCOME)
        }
        renewals = declared.family
        meters.observedGauge("$prefix.$REMAINING", configure = {
            unit = MeasureUnit.SECONDS
            description = "The time the certificate of the service on the mesh has left."
        }) {
            val remaining = validity().notAfter - clock.now()
            observe(remaining.toDouble(DurationUnit.SECONDS).coerceAtLeast(0.0))
        }
    }

    /**
     * Counts a renewal that succeeded.
     *
     * @since 1.0.0
     */
    public fun renewed() {
        renewals.with(RENEWED).increment()
    }

    /**
     * Counts an attempt that failed.
     *
     * @since 1.0.0
     */
    public fun failed() {
        renewals.with(FAILED).increment()
    }
}
