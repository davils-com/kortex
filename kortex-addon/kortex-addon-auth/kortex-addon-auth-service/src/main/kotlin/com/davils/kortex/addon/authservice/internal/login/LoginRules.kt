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

import com.davils.kortex.addon.authservice.TotpDigest
import com.davils.kortex.addon.authservice.internal.passkey.RelyingParty
import com.davils.kortex.addon.authservice.internal.session.SessionRules
import com.davils.kortex.addon.authservice.internal.throttle.ThrottleRule
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

internal class LoginRules(
    val party: RelyingParty,
    val account: ThrottleRule = ThrottleRule.account,
    val network: ThrottleRule = ThrottleRule.network,
    val message: ThrottleRule = ThrottleRule.message,
    val session: SessionRules = SessionRules(),
    val attemptLifetime: Duration = 5.minutes,
    val isSecondFactorRequired: Boolean = false,
    val freshness: Duration = 10.minutes,
    val totp: TotpDigest = TotpDigest.Sha1,
)
