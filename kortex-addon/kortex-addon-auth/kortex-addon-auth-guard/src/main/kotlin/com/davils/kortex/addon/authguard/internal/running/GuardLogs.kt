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

package com.davils.kortex.addon.authguard.internal.running

import com.davils.kore.kheck.Logger
import com.davils.kore.kheck.error
import com.davils.kore.kheck.info
import com.davils.kortex.addon.authguard.AuthGuardEvent

internal fun Logger.log(event: AuthGuardEvent) {
    when (event) {
        AuthGuardEvent.Current -> info { "The keys and the ended sessions are known, and tokens are checked" }
        AuthGuardEvent.Outdated -> error { "The auth service did not answer for too long, and every token is refused" }
        is AuthGuardEvent.Undeclared -> error { "${event.permission} is asked for, but not declared, and refused" }
        is AuthGuardEvent.Probed -> info { "${event.permission} would be refused: ${event.reason}" }
        AuthGuardEvent.CatalogRefused -> error { "A permission of this agent belongs to another agent" }
    }
}
