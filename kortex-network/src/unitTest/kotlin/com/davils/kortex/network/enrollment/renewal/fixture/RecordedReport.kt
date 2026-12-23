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

package com.davils.kortex.network.enrollment.renewal.fixture

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.enrollment.EnrollmentFailure
import com.davils.kortex.network.enrollment.renewal.RenewalReport
import com.davils.kortex.network.enrollment.renewal.Validity
import kotlin.time.Duration

internal const val RENEWED: String = "renewed"

internal class RecordedReport : RenewalReport {
    val told: MutableList<String> = mutableListOf()

    override fun renewed(validity: Validity) {
        told += RENEWED
    }

    override fun failed(failure: EnrollmentFailure, attempt: Int, remaining: Duration) {
        told += "failed $failure $attempt $remaining"
    }

    override fun expired(validity: Validity) {
        told += "expired $validity"
    }
}
