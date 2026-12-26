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

import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authservice.fixture.LoginBench
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter
import com.davils.kortex.addon.authservice.internal.factor.Factors
import com.davils.kortex.addon.authservice.internal.login.LoginResult
import com.davils.kortex.addon.authservice.internal.permission.Operator
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PlatformRoles
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlin.uuid.Uuid

private const val HELPER: String = "helper"
private const val EMAIL: String = "miriam@example.org"

private suspend fun RoleBench.helper(): Operator {
    val helping = person(HELPER)
    give(helping, AgentsRoleGrant(PlatformRoles.HELPDESK)).given()
    return helping
}

private suspend fun RoleBench.stateOf(account: Uuid): AccountState? =
    bench.within { AccountDirectory(this, bench.tenantId).find(account) }?.state

class AccountChangesTest : FunSpec({
    context("an invitation") {
        test("goes to a mail address and nowhere else") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                val refused = accounts.invite(roles.owner, "no address")
                refused.problem() shouldBe PermissionProblem.Invalid
                val sent = accounts.invite(roles.owner, EMAIL)
                sent.given()
            }
        }
    }

    context("the factors of an account without a mail address") {
        test("are removed without a mail") {
            RoleBench.open { roles ->
                val account = roles.bench.account()
                roles.bench.authenticator(account)
                val reset = roles.desk.accounts.resetFactors(roles.owner, account)
                reset.given()
                roles.bench.mailed().shouldBeEmpty()
            }
        }
    }

    context("blocking an account") {
        test("ends its sessions at once and keeps it out until it is allowed again") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                val account = roles.bench.account()
                val signedIn = roles.bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                val helping = roles.helper()
                accounts.block(helping, account).given()
                roles.bench.resume(signedIn.token).shouldBeNull()
                roles.bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.NotActive>()
                roles.stateOf(account) shouldBe AccountState.Disabled
                accounts.allow(helping, account).given()
                roles.bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
            }
        }

        test("needs the permission, another account and one that exists") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                val miriam = roles.person("miriam")
                val helping = roles.helper()
                accounts.block(miriam, helping.account).problem() shouldBe PermissionProblem.NotAllowed
                accounts.block(helping, helping.account).problem() shouldBe PermissionProblem.Own
                accounts.block(helping, Uuid.random()).problem() shouldBe PermissionProblem.Unknown
            }
        }
    }

    context("an account with more rights than the operator") {
        test("cannot be blocked, removed, signed out or stripped of its factors") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                val helping = roles.helper()
                val owner = roles.owner.account
                val refused = listOf(
                    accounts.block(helping, owner),
                    accounts.remove(helping, owner),
                    accounts.signOut(helping, owner),
                    accounts.resetFactors(helping, owner),
                )
                refused.map { outcome -> outcome.problem() }.toSet() shouldBe setOf(PermissionProblem.Beyond)
                roles.stateOf(owner) shouldBe AccountState.Active
            }
        }
    }

    context("the last owner") {
        test("cannot leave until there is another one") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                accounts.leave(roles.owner).problem() shouldBe PermissionProblem.LastOwner
                roles.give(roles.person("second"), AgentsRoleGrant(PlatformRoles.OWNER)).given()
                accounts.leave(roles.owner).given()
                roles.stateOf(roles.owner.account).shouldBeNull()
            }
        }
    }

    context("removing the second factors") {
        test("ends the sessions, tells the user and lets the password alone sign in") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                val account = roles.bench.account(email = EMAIL)
                roles.bench.authenticator(account)
                roles.bench.recoveryCodes(account)
                roles.bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.FactorNeeded>()
                accounts.resetFactors(roles.helper(), account).given()
                val left = roles.bench.within {
                    Factors(transaction = this, tenant = roles.bench.tenantId, account = account).methods()
                }
                left.shouldBeEmpty()
                roles.bench.login(LoginBench.PHRASE).shouldBeInstanceOf<LoginResult.SignedIn>()
                val kinds = roles.bench.mailed().map { (kind, _) -> kind }
                kinds shouldContain "factor-removed"
            }
        }
    }

    context("an invitation") {
        test("reaches a new address with a token and refuses one that is taken or none") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                val helping = roles.helper()
                accounts.invite(helping, "New@Example.org").given()
                val (kind, token) = roles.bench.mailed().single()
                kind shouldBe "invitation"
                token.shouldNotBeNull()
                val _ = roles.bench.account(email = EMAIL)
                accounts.invite(helping, EMAIL).problem() shouldBe PermissionProblem.Taken
                accounts.invite(helping, "nobody").problem() shouldBe PermissionProblem.Invalid
            }
        }
    }

    context("removing an account") {
        test("deletes it and leaves the audit trail") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                val account = roles.bench.account()
                accounts.remove(roles.owner, account).given()
                roles.stateOf(account).shouldBeNull()
                val found = roles.desk.reading.audit(roles.owner, AuditFilter(account = account))
                found.given().map { record -> record.entry.action } shouldContainExactly listOf("account.remove")
            }
        }
    }
})
