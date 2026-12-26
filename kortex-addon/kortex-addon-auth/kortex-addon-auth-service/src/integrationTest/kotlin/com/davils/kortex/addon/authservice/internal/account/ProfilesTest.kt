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

package com.davils.kortex.addon.authservice.internal.account

import com.davils.kortex.addon.authservice.Presence
import com.davils.kortex.addon.authservice.RegistrationField
import com.davils.kortex.addon.authservice.fixture.AuthDatabase
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.Servers
import com.davils.kortex.addon.authservice.fixture.orThrow
import com.davils.kortex.addon.authservice.fixture.request
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRequest
import com.davils.kortex.addon.authservice.internal.registration.RegistrationResult
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import com.davils.kortex.addon.authservice.internal.registration.Registrations
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive

private const val COMPANY: String = "company"
private const val VALUE: String = "Acme"

class ProfilesTest : FunSpec({
    context("the fields of a profile") {
        test("are shown in the clear, and empty when they can no longer be opened") {
            AuthDatabase(Servers.shared()).migrated { database ->
                val bench = LoginBench.of(database)
                val tenant = bench.tenantId
                val rules = RegistrationRules(
                    identifiers = mapOf(IdentifierKind.Username to Presence.Required),
                    fields = listOf(RegistrationField(name = COMPANY, isSealed = true)),
                )
                val registrations = Registrations(
                    database = bench.tenants,
                    tools = bench.tools,
                    rules = rules,
                    guard = bench.guard,
                    inspection = bench.inspection,
                )
                val request = RegistrationRequest(
                    identifiers = mapOf(IdentifierKind.Username to LoginBench.NAME),
                    password = SecretText.of(LoginBench.PHRASE),
                    fields = mapOf(COMPANY to JsonPrimitive(VALUE)),
                    invitation = null,
                )
                val created = registrations.register(tenant = tenant, request = request, origin = bench.origin)
                created.orThrow().shouldBeInstanceOf<RegistrationResult.Created>()
                val signed = bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                val account = signed.session.account
                val profiles = Profiles(bench.tenants, bench.tools.sealing)
                profiles.load(tenant, account).orThrow().fields shouldBe mapOf(COMPANY to JsonPrimitive(VALUE))
                bench.execute("update kortex_auth.attributes set sealed = decode('00', 'hex')")
                profiles.load(tenant, account).orThrow().fields shouldBe mapOf(COMPANY to JsonNull)
            }
        }
    }
})
