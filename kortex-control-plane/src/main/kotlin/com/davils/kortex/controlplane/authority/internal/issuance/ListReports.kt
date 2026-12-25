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

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.kollect.core.meter.MeasureUnit
import com.davils.kortex.controlplane.authority.AuthorityEvent
import kotlin.time.DurationUnit

private const val LISTS: String = "kortex.authority.revocation.lists"
private const val REMAINING: String = "kortex.authority.revocation.remaining"
private const val OUTCOME: String = "outcome"
private const val PUBLISHED: String = "published"
private const val FAILED: String = "failed"

internal class ListReports(
    meters: MeterRegistry,
    published: PublishedList,
    private val emit: (AuthorityEvent) -> Unit,
) {
    private val lists: Family<Counter>

    init {
        val declared = meters.counter(LISTS) {
            description = "The revocation lists this instance was to publish by how that ended."
            labelKeys(OUTCOME)
        }
        lists = declared.family
        meters.observedGauge(REMAINING, configure = {
            unit = MeasureUnit.SECONDS
            description = "The time the published revocation list of the authority has left."
        }) {
            observe(published.remaining.toDouble(DurationUnit.SECONDS).coerceAtLeast(0.0))
        }
    }

    fun report(event: AuthorityEvent) {
        val outcome = FAILED.takeIf { event is AuthorityEvent.RevocationListFailed } ?: PUBLISHED
        lists.with(outcome).increment()
        emit(event)
    }
}
