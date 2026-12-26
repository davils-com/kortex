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

package com.davils.kortex.addon.authguard.internal.permission

import com.davils.kollect.core.Family
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meter.Counter
import com.davils.kortex.addon.authguard.AuthGuardEvent
import com.davils.kortex.addon.authguard.permission.Decision
import com.davils.kortex.addon.authguard.permission.DecisionReason

internal class Verdicts(meters: MeterRegistry, private val announce: (AuthGuardEvent) -> Unit) {
    private val counted: Family<Counter>

    init {
        val declared = meters.counter("kortex.auth.guard.permissions") {
            description = "The questions for a permission by what decided them."
            labelKeys("reason")
        }
        counted = declared.family
    }

    fun count(decision: Decision) {
        val reason = PROBED.takeIf { decision.isProbed } ?: decision.reason.name.lowercase()
        counted.with(reason).increment()
        if (decision.isProbed) announce(AuthGuardEvent.Probed(decision.permission, decision.reason))
        val isUndeclared = decision.reason == DecisionReason.Undeclared
        if (isUndeclared) announce(AuthGuardEvent.Undeclared(decision.permission))
    }

    private companion object {
        private const val PROBED: String = "probed"
    }
}
