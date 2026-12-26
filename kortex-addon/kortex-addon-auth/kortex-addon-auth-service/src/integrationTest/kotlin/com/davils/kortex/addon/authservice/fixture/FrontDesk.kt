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

package com.davils.kortex.addon.authservice.fixture

import com.davils.kortex.addon.authservice.PasswordRules
import com.davils.kortex.addon.authservice.internal.key.SealingKms
import com.davils.kortex.addon.authservice.internal.key.SigningKeys
import com.davils.kortex.addon.authservice.internal.login.LoginRules
import com.davils.kortex.addon.authservice.internal.login.Toolbox
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import com.davils.kortex.addon.authservice.internal.tenant.TenantDirectory
import com.davils.kortex.addon.authservice.internal.web.Desks
import com.davils.kortex.addon.authservice.internal.web.Rulings
import com.davils.krypt.core.SecretText

internal class FrontDesk(
    private val bench: LoginBench,
    @Volatile var login: LoginRules,
    private val registration: RegistrationRules,
) {
    private val directory: TenantDirectory = TenantDirectory(bench.tenants, bench.clock)

    @Volatile
    var tools: Toolbox = bench.tools

    @Volatile
    var isLeavingAllowed: Boolean = true

    private val tokens: TokenRules = TokenRules(
        address = SoftKey.ORIGIN,
        loginPage = "${SoftKey.ORIGIN}/login?tenant={tenant}#authorization={token}",
        home = SoftKey.ORIGIN,
    )

    val keys: SigningKeys = SigningKeys(
        database = bench.tenants,
        kms = SealingKms(bench.tools.sealing),
        rules = tokens.signing,
        clock = bench.clock,
        crypto = bench.tools.crypto,
    )

    val code: SecretText = bench.tools.tokens.next()

    fun desks(): Desks = Desks(
        directory = directory,
        database = bench.tenants,
        tools = tools,
        keys = keys,
        alarm = { },
        codes = mapOf("t-${bench.tenantId}" to code),
    ) { rulings() }

    private fun rulings(): Rulings = Rulings(
        login = login,
        registration = registration,
        password = PasswordRules(),
        tokens = tokens,
        isLeavingAllowed = isLeavingAllowed,
        isKnown = { password -> password.reveal { text -> text.concatToString() == LoginBench.KNOWN } },
    )
}
