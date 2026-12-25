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

package com.davils.kortex.network.server.internal.admission

import com.davils.kapi.runtime.server.admission.AdmissionPermit
import com.davils.kontinuity.adaptive.LimiterPermit
import kotlin.time.Duration

internal class LimitedPermit(
    private val permit: LimiterPermit,
    private val operation: String,
    private val estimates: Estimates,
    private val waiting: BodyWaiting? = null,
) : AdmissionPermit {
    override fun complete(handlerDuration: Duration, status: Int) {
        if (!handlerDuration.isPositive()) return permit.ignored()
        if (status in dropping) return permit.dropped()
        succeeded(handlerDuration - (waiting?.total ?: Duration.ZERO))
    }

    override fun release() {
        permit.ignored()
    }

    private fun succeeded(worked: Duration) {
        if (!worked.isPositive()) return permit.ignored()
        permit.succeeded(worked)
        estimates.record(operation, worked)
    }

    private companion object {
        private const val UNAVAILABLE: Int = 503
        private const val GATEWAY_TIMEOUT: Int = 504

        private val dropping: Set<Int> = setOf(UNAVAILABLE, GATEWAY_TIMEOUT)
    }
}
