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

package com.davils.kortex.addon.authservice.internal.password

import com.davils.kortex.addon.authservice.PasswordProblem
import com.davils.krypt.core.SecretText
import kotlin.time.Instant

internal sealed interface PasswordResult {
    class Changed(val device: SecretText?) : PasswordResult {
        override fun toString(): String = "Changed"
    }

    class Invalid(val problems: Set<PasswordProblem>) : PasswordResult {
        override fun toString(): String = "Invalid($problems)"
    }

    class Throttled(val until: Instant) : PasswordResult {
        override fun toString(): String = "Throttled(until=$until)"
    }

    data object MessageSent : PasswordResult

    data object Refused : PasswordResult

    data object Overloaded : PasswordResult
}
