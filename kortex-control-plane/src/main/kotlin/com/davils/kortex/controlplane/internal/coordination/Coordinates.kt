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

package com.davils.kortex.controlplane.internal.coordination

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal object Coordinates {
    const val MAX_VALUE_LENGTH: Int = 4096

    val ttls: ClosedRange<Duration> = 2.seconds..5.minutes

    val retentions: ClosedRange<Duration> = 1.seconds..30.days

    private val services: Regex = Regex("[a-z0-9]([-a-z0-9]{0,61}[a-z0-9])?")
    private val leases: Regex = Regex("[a-z0-9]([-a-z0-9.]{0,126}[a-z0-9])?")
    private val keys: Regex = Regex("[a-z0-9]([-a-z0-9._]{0,126}[a-z0-9])?")
    private val holders: Regex = Regex("[A-Za-z0-9._:-]{1,128}")

    fun isValid(scope: Scope, key: String? = null): Boolean {
        val isKeyValid = key?.let(keys::matches) != false
        return services.matches(scope.service) && leases.matches(scope.lease) && isKeyValid
    }

    fun isValid(scope: Scope, holder: String, ttl: Duration): Boolean =
        isValid(scope) && holders.matches(holder) && ttl in ttls
}
