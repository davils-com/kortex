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

import com.davils.kortex.addon.authservice.FieldProblem
import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.kortex.addon.authservice.internal.account.AccountState
import kotlin.time.Instant

internal sealed interface RegistrationResult {
    class Created(val state: AccountState) : RegistrationResult {
        override fun toString(): String = "Created($state)"
    }

    data object MessageSent : RegistrationResult

    class Invalid(val fields: Map<String, FieldProblem>, val password: Set<PasswordProblem>) : RegistrationResult {
        override fun toString(): String = "Invalid($fields, $password)"
    }

    class Throttled(val until: Instant) : RegistrationResult {
        override fun toString(): String = "Throttled(until=$until)"
    }

    data object NotAllowed : RegistrationResult

    data object Overloaded : RegistrationResult
}
