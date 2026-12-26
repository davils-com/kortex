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

package com.davils.kortex.controlplane.internal.coordination

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.core.coordination.CoordinationNames
import kotlin.time.Duration

internal object Coordinates {
    const val MAX_VALUE_LENGTH: Int = CoordinationNames.MAX_VALUE_LENGTH

    val retentions: ClosedRange<Duration> get() = CoordinationNames.retentions

    private val services: Regex = Regex("[a-z0-9]([-a-z0-9]{0,61}[a-z0-9])?")

    fun isValid(scope: Scope, key: String? = null): Boolean {
        val isKeyValid = key?.let(CoordinationNames::isKey) != false
        return services.matches(scope.service) && CoordinationNames.isLease(scope.lease) && isKeyValid
    }

    fun isValid(scope: Scope, holder: String, ttl: Duration): Boolean =
        isValid(scope) && CoordinationNames.isCampaign(lease = scope.lease, holder = holder, ttl = ttl)
}
