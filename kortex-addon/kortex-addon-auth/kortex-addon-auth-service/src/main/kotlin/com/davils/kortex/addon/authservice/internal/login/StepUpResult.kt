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

package com.davils.kortex.addon.authservice.internal.login

import com.davils.kortex.addon.authservice.internal.session.Session
import kotlin.time.Instant

internal sealed interface StepUpResult {
    class Raised(val session: Session) : StepUpResult {
        override fun toString(): String = "Raised($session)"
    }

    class Throttled(val until: Instant) : StepUpResult {
        override fun toString(): String = "Throttled(until=$until)"
    }

    data object Refused : StepUpResult

    data object Overloaded : StepUpResult
}
