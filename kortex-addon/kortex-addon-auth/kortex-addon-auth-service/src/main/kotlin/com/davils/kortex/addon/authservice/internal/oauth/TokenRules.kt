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

package com.davils.kortex.addon.authservice.internal.oauth

import com.davils.kortex.addon.authservice.internal.key.SigningRules
import com.davils.kortex.addon.authservice.internal.tenant.Tenant
import com.davils.krypt.core.SecretText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

internal class TokenRules(
    val address: String,
    val loginPage: String,
    val home: String,
    val access: Duration = 5.minutes,
    val offline: Duration = 90.days,
    val signing: SigningRules = SigningRules(),
) {
    val code: Duration = 1.minutes
    val pushed: Duration = 1.minutes
    val pending: Duration = 30.minutes
    val idle: Duration = 30.days

    fun issuerOf(tenant: Tenant): String = "$address/auth/${tenant.slug}"

    fun loginPageOf(tenant: Tenant, token: SecretText): String {
        val named = loginPage.replace(oldValue = "{tenant}", newValue = tenant.slug)
        return token.reveal { text -> named.replace(oldValue = "{token}", newValue = text.concatToString()) }
    }
}
