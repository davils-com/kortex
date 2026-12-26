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

package com.davils.kortex.addon.authservice.internal.administration

import com.davils.kortex.addon.authservice.PasswordRules
import com.davils.kortex.addon.authservice.RegistrationMode
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.fixture.rulesOf
import com.davils.kortex.addon.authservice.internal.oauth.TokenRules
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.registration.RegistrationRules
import com.davils.kortex.addon.authservice.internal.tenant.TenantSettings
import com.davils.kortex.addon.authservice.internal.web.Rulings
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.minutes

private const val LONG: Int = 20

private val rulings: Rulings = Rulings(
    login = rulesOf(isSecondFactorRequired = true),
    registration = RegistrationRules(mode = RegistrationMode.Invitation),
    password = PasswordRules(),
    tokens = TokenRules(
        address = "https://login.example.org",
        loginPage = "https://login.example.org/login",
        home = "https://login.example.org",
    ),
    isKnown = { false },
)

class SettingsChangesTest : FunSpec({
    context("the settings of a tenant") {
        test("only tighten what the installation demands") {
            val tightening = Tightening(rulings)
            val loose = TenantSettings(
                registration = RegistrationMode.Open,
                isSecondFactorRequired = false,
                minimumLength = 1,
                idleMinutes = 1_000_000,
                longestMinutes = 0,
                proofMinutes = 1_000_000,
            )
            tightening.problems(loose) shouldContainExactly listOf(
                "registration",
                "isSecondFactorRequired",
                "minimumLength",
                "idleMinutes",
                "longestMinutes",
                "proofMinutes",
            )
            tightening.problems(TenantSettings(minimumLength = 1_000_000)) shouldContainExactly listOf("minimumLength")
            tightening.problems(TenantSettings()).shouldBeEmpty()
            val strict = TenantSettings(registration = RegistrationMode.Closed, minimumLength = LONG, idleMinutes = 5)
            tightening.problems(strict).shouldBeEmpty()
            val applied = tightening.apply(strict)
            applied.registration.mode shouldBe RegistrationMode.Closed
            applied.password.minimumLength shouldBe LONG
            applied.login.session.idle shouldBe 5.minutes
            applied.login.isSecondFactorRequired shouldBe true
        }

        test("stay strict when the installation became stricter than what was stored") {
            val stored = TenantSettings(registration = RegistrationMode.Open, isSecondFactorRequired = false)
            val applied = Tightening(rulings).apply(stored)
            applied.registration.mode shouldBe RegistrationMode.Invitation
            applied.login.isSecondFactorRequired shouldBe true
        }

        test("change by revision, so that nobody overwrites the change of another") {
            RoleBench.open { roles ->
                val changes = SettingsChanges(roles.desk, Tightening(rulings))
                val read = changes.read(roles.owner).given()
                val next = TenantSettings(minimumLength = LONG)
                changes.put(operator = roles.owner, base = read.revision, settings = next).given()
                changes.read(roles.owner).given().settings shouldBe next
                val stale = changes.put(operator = roles.owner, base = read.revision, settings = TenantSettings())
                stale.problem() shouldBe PermissionProblem.Stale
                val loose = TenantSettings(minimumLength = 1)
                val refused = changes.put(operator = roles.owner, base = read.revision + 1, settings = loose)
                refused.problem() shouldBe PermissionProblem.Invalid
                val miriam = roles.person("miriam")
                changes.read(miriam).problem() shouldBe PermissionProblem.NotAllowed
                val foreign = changes.put(operator = miriam, base = read.revision + 1, settings = TenantSettings())
                foreign.problem() shouldBe PermissionProblem.NotAllowed
            }
        }
    }
})
