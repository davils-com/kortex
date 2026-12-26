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

import com.davils.kortex.addon.authservice.internal.factor.Method
import com.davils.kortex.addon.authservice.internal.passkey.PasskeyRequest
import com.davils.krypt.core.SecretText
import kotlin.time.Instant

internal class Opening(val token: SecretText, val passkey: PasskeyRequest, val expiresAt: Instant) {
    fun factorNeeded(methods: Set<Method>): LoginResult.FactorNeeded = LoginResult.FactorNeeded(
        token = token,
        methods = methods,
        passkey = passkey.takeIf { Method.Passkey in methods },
        expiresAt = expiresAt,
    )
}
