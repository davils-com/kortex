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
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.internal.account.AccountState
import com.davils.kortex.addon.authservice.internal.audit.AuditFilter
import com.davils.kortex.addon.authservice.internal.audit.AuditTrail
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PlatformRoles
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

private const val MIRIAM: String = "miriam"
private const val JONAS: String = "jonas"
private const val INVITED: String = "account.invite"
private const val INVITATIONS: Int = 5
private const val PAGE: Int = 3
private const val OLD: String = "old"

class AdminReadingTest : FunSpec({
    context("the accounts") {
        test("come in pages, by state and by name") {
            RoleBench.open { roles ->
                val reading = roles.desk.reading
                val miriam = roles.person(MIRIAM)
                val _ = roles.person(JONAS)
                val first = reading.accounts(operator = roles.owner, state = null, after = null, limit = 2).given()
                val last = first.last().id
                val rest = reading.accounts(operator = roles.owner, state = null, after = last, limit = 2).given()
                val names = (first + rest).map { account -> account.name }
                names shouldContainExactlyInAnyOrder listOf("owner", MIRIAM, JONAS)
                val state = AccountState.Waiting
                val waiting = reading.accounts(operator = roles.owner, state = state, after = null, limit = 2)
                waiting.given().shouldBeEmpty()
                val found = reading.named(roles.owner, "MIRIAM").given()
                found.map { account -> account.id } shouldContainExactly listOf(miriam.account)
            }
        }

        test("show what a user is and holds, and nothing to someone without the permission") {
            RoleBench.open { roles ->
                val reading = roles.desk.reading
                val miriam = roles.person(MIRIAM)
                roles.give(miriam, AgentsRoleGrant(PlatformRoles.AUDITOR)).given()
                val details = reading.account(roles.owner, miriam.account).given()
                details.assignments.map { held -> held.grant.role } shouldContainExactly listOf(PlatformRoles.AUDITOR)
                details.methods.shouldBeEmpty()
                val stranger = roles.person(JONAS)
                reading.account(stranger, miriam.account).problem() shouldBe PermissionProblem.NotAllowed
                reading.account(stranger, Uuid.random()).problem() shouldBe PermissionProblem.NotAllowed
                reading.account(roles.owner, Uuid.random()).problem() shouldBe PermissionProblem.Unknown
                reading.own(miriam).given() shouldHaveSize 1
            }
        }
    }

    context("the audit trail") {
        test("comes in pages without a gap and only to an auditor") {
            RoleBench.open { roles ->
                val reading = roles.desk.reading
                val accounts = roles.desk.accounts
                repeat(INVITATIONS) { number -> accounts.invite(roles.owner, "a$number@example.org").given() }
                val first = reading.audit(roles.owner, AuditFilter(action = INVITED, limit = PAGE)).given()
                val last = first.last()
                val next = AuditFilter(
                    action = INVITED,
                    before = last.at,
                    beforeId = last.id,
                    limit = PAGE,
                )
                val rest = reading.audit(roles.owner, next).given()
                (first + rest).distinctBy { record -> record.id } shouldHaveSize INVITATIONS
                val miriam = roles.person(MIRIAM)
                reading.audit(miriam, AuditFilter()).problem() shouldBe PermissionProblem.NotAllowed
            }
        }

        test("never loses an entry younger than ninety days") {
            RoleBench.open { roles ->
                val accounts = roles.desk.accounts
                accounts.invite(roles.owner, "a@example.org").given()
                val bench = roles.bench
                bench.within { AuditTrail(this, bench.tenantId).trim(bench.clock.now() + 1.days) } shouldBe 0
                bench.execute(
                    "insert into kortex_auth.audit (tenant, id, at, action, outcome) values " +
                        "('${bench.tenantId}', '${Uuid.random()}', now() - interval '91 days', '$OLD', '$OLD')",
                )
                bench.within { AuditTrail(this, bench.tenantId).trim(bench.clock.now() + 1.days) } shouldBe 1
                val left = roles.desk.reading.audit(roles.owner, AuditFilter(action = OLD))
                left.given().shouldBeEmpty()
            }
        }
    }
})
