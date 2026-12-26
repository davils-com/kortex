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

package com.davils.kortex.addon.authservice.internal.registration

import com.davils.kortex.addon.authservice.Presence
import com.davils.kortex.addon.authservice.RegistrationCheck
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.internal.account.IdentifierKind
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleRule
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours

internal class RegistrationRules(
    val mode: RegistrationMode = RegistrationMode.Open,
    val identifiers: Map<IdentifierKind, Presence> = mapOf(
        IdentifierKind.Username to Presence.Optional,
        IdentifierKind.Email to Presence.Required,
    ),
    val fields: List<RegistrationField> = emptyList(),
    val verification: Duration = 24.hours,
    val messages: ThrottleRule = ThrottleRule.message,
    val checks: () -> List<RegistrationCheck> = { emptyList() },
)
