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

import com.davils.kortex.addon.authservice.internal.factor.RecoveryCodes
import com.davils.kortex.addon.authservice.internal.password.Passwords
import com.davils.kortex.addon.authservice.internal.secret.Ids
import com.davils.kortex.addon.authservice.internal.secret.Sealing
import com.davils.kortex.addon.authservice.internal.secret.SecretTokens
import com.davils.kortex.core.configuration.KeyRing
import com.davils.kortex.core.configuration.RingKey
import com.davils.krypt.primitive.Crypto
import kotlin.time.Clock

internal class Toolbox(
    val crypto: Crypto,
    val clock: Clock,
    val index: RingKey,
    val peppers: () -> KeyRing,
    val passwords: Passwords,
    val sealing: Sealing,
) {
    val ids: Ids = Ids(crypto.environment.random)
    val tokens: SecretTokens = SecretTokens(crypto)
    val recovery: RecoveryCodes = RecoveryCodes(crypto)
}
