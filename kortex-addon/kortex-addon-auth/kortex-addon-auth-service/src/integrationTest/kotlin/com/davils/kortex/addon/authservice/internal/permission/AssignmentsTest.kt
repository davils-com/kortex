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

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.fixture.subjectOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private const val MIRIAM: String = "miriam"
private const val SECOND: String = "second"
private const val NOBODY: String = "nobody"
private const val NOWHERE: String = "nowhere"
private const val TELLER: String = "teller"
private const val AUDITOR: String = "books"
private const val HELPER: String = "helper"
private const val BIG: String = "big"
private const val NORTH: String = "north"
private const val CITY: String = "city"
private const val SOUTH: String = "south"

private val small = AgentsCondition(kind = "number", name = "amount", most = "100")
private val teller = PolicyRole(name = TELLER, title = "Teller", allow = listOf(AgentsRule(RoleBench.REFUND)))
private val auditor = PolicyRole(name = AUDITOR, title = "Books", allow = listOf(AgentsRule(RoleBench.READ)))
private val big = PolicyRole(
    name = BIG,
    title = "Big refunds",
    allow = listOf(AgentsRule("payment.*")),
    isApprovalRequired = true,
    emergencyMinutes = 30,
)
private val helper = PolicyRole(
    name = HELPER,
    title = "Helper",
    allow = listOf(
        AgentsRule(AdminPermissions.ASSIGNMENTS_WRITE),
        AgentsRule(AdminPermissions.GROUPS_WRITE),
        AgentsRule(RoleBench.READ),
        AgentsRule(RoleBench.REFUND, listOf(small)),
    ),
)
private val document = PolicyDocument(
    roles = listOf(teller, auditor, big, helper),
    exclusions = listOf(setOf(TELLER, AUDITOR)),
)

class AssignmentsTest : FunSpec({
    context("giving a role") {
        test("needs the permission for it and a login with two factors") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                val weak = Operator(
                    account = roles.owner.account,
                    assurance = Assurance.Single,
                    authenticatedAt = roles.owner.authenticatedAt,
                    network = null,
                )
                val grant = AgentsRoleGrant(TELLER)
                roles.give(to = roles.owner, grant = grant, by = miriam).problem() shouldBe PermissionProblem.NotAllowed
                roles.give(to = miriam, grant = grant, by = weak).problem() shouldBe PermissionProblem.Weak
                roles.give(miriam, grant).problem() shouldBe null
                roles.rolesOf(miriam) shouldContainExactly listOf(TELLER)
            }
        }

        test("never gives more than the giver has") {
            RoleBench.open { roles ->
                roles.publish(document)
                val helping = roles.person(HELPER)
                val miriam = roles.person(MIRIAM)
                roles.give(helping, AgentsRoleGrant(HELPER)).given()
                val owning = AgentsRoleGrant(PlatformRoles.OWNER)
                roles.give(to = miriam, grant = owning, by = helping).problem() shouldBe PermissionProblem.Beyond
                val refunding = AgentsRoleGrant(TELLER)
                roles.give(to = miriam, grant = refunding, by = helping).problem() shouldBe PermissionProblem.Beyond
                val reading = AgentsRoleGrant(AUDITOR)
                roles.give(to = miriam, grant = reading, by = helping).problem() shouldBe null
                roles.give(to = helping, grant = reading, by = helping).problem() shouldBe PermissionProblem.Own
            }
        }

        test("stays inside the unit of the giver and ends no later") {
            RoleBench.open { roles ->
                roles.publish(document)
                listOf(NORTH to null, CITY to NORTH, SOUTH to null).forEach { (id, parent) ->
                    val units = roles.desk.units
                    units.put(roles.owner, OrganizationUnit(id = id, parent = parent, name = id)).given()
                }
                val end = roles.bench.clock.now() + 1.hours
                val helping = roles.person(HELPER)
                val miriam = roles.person(MIRIAM)
                roles.give(helping, AgentsRoleGrant(role = HELPER, unit = NORTH, end = end)).given()
                val wanted = mapOf(
                    AgentsRoleGrant(role = AUDITOR, unit = CITY, end = end) to null,
                    AgentsRoleGrant(role = AUDITOR, unit = CITY) to PermissionProblem.Beyond,
                    AgentsRoleGrant(role = AUDITOR, unit = SOUTH, end = end) to PermissionProblem.NotAllowed,
                    AgentsRoleGrant(role = AUDITOR, end = end) to PermissionProblem.NotAllowed,
                    AgentsRoleGrant(role = AUDITOR, unit = NOWHERE, end = end) to PermissionProblem.NotAllowed,
                )
                wanted.forEach { (grant, problem) ->
                    roles.give(to = miriam, grant = grant, by = helping).problem() shouldBe problem
                }
            }
        }

        test("refuses what cannot be") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                val now = roles.bench.clock.now()
                val wrong = listOf(
                    AgentsRoleGrant(NOBODY),
                    AgentsRoleGrant(role = TELLER, unit = NOWHERE),
                    AgentsRoleGrant(role = TELLER, resource = "a-1"),
                    AgentsRoleGrant(role = TELLER, end = now),
                    AgentsRoleGrant(role = TELLER, begin = now + 2.hours, end = now + 1.hours),
                )
                wrong.forEach { grant -> roles.give(miriam, grant).problem() shouldBe PermissionProblem.Invalid }
                val strangers = listOf(
                    Subject(SubjectKind.User, NOBODY),
                    Subject(SubjectKind.Client, NOBODY),
                    Subject(SubjectKind.Service, "payment"),
                )
                strangers.forEach { subject ->
                    val refused = roles.give(to = subject, grant = AgentsRoleGrant(TELLER))
                    refused.problem() shouldBe PermissionProblem.Unknown
                }
                val service = Subject(SubjectKind.Service, "spiffe://acme/payment")
                roles.give(to = service, grant = AgentsRoleGrant(TELLER)).problem() shouldBe null
            }
        }
    }

    context("roles that exclude each other") {
        test("never meet in one user, directly or by a group") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                val groups = roles.desk.groups
                val books = groups.add(roles.owner, "Books").given()
                roles.give(to = subjectOf(books.id), grant = AgentsRoleGrant(AUDITOR)).given()
                val held = roles.give(miriam, AgentsRoleGrant(TELLER)).given()
                roles.give(miriam, AgentsRoleGrant(AUDITOR)).problem() shouldBe PermissionProblem.Excluded
                val joining = groups.join(operator = roles.owner, id = books.id, account = miriam.account)
                joining.problem() shouldBe PermissionProblem.Excluded
                val assignments = roles.desk.assignments
                assignments.end(roles.owner, held.id).given()
                groups.join(operator = roles.owner, id = books.id, account = miriam.account).given()
                roles.rolesOf(miriam) shouldContainExactly listOf(AUDITOR)
                roles.give(miriam, AgentsRoleGrant(TELLER)).problem() shouldBe PermissionProblem.Excluded
                val group = subjectOf(books.id)
                roles.give(to = group, grant = AgentsRoleGrant(TELLER)).problem() shouldBe PermissionProblem.Excluded
            }
        }
    }

    context("a role that needs an approval") {
        test("counts only after somebody else agreed") {
            RoleBench.open { roles ->
                roles.publish(document)
                val second = roles.person(SECOND)
                val miriam = roles.person(MIRIAM)
                roles.give(second, AgentsRoleGrant(PlatformRoles.OWNER)).given()
                val pending = roles.give(miriam, AgentsRoleGrant(BIG)).given()
                pending.state shouldBe AssignmentState.Pending
                roles.rolesOf(miriam).shouldBeEmpty()
                val assignments = roles.desk.assignments
                val own = assignments.decide(operator = roles.owner, id = pending.id, isApproved = true)
                own.problem() shouldBe PermissionProblem.Own
                assignments.decide(operator = second, id = pending.id, isApproved = true).given()
                roles.rolesOf(miriam) shouldContainExactly listOf(BIG)
                val again = assignments.decide(operator = second, id = pending.id, isApproved = false)
                again.problem() shouldBe PermissionProblem.Unknown
            }
        }

        test("is never given by a group") {
            RoleBench.open { roles ->
                roles.publish(document)
                val groups = roles.desk.groups
                val group = groups.add(roles.owner, "All").given()
                val given = roles.give(to = subjectOf(group.id), grant = AgentsRoleGrant(BIG))
                given.problem() shouldBe PermissionProblem.Invalid
            }
        }
    }

    context("an emergency role") {
        test("is taken for a short time, with a reason and an alarm") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                val second = roles.person(SECOND)
                roles.give(second, AgentsRoleGrant(PlatformRoles.OWNER)).given()
                val giving = roles.give(to = miriam, grant = AgentsRoleGrant(BIG), kind = AssignmentKind.Eligible)
                val eligible = giving.given()
                val assignments = roles.desk.assignments
                assignments.decide(operator = second, id = eligible.id, isApproved = true).given()
                roles.rolesOf(miriam).shouldBeEmpty()
                val wanted = listOf("" to 10.minutes, RoleBench.REASON to 31.minutes)
                wanted.forEach { (reason, lifetime) ->
                    val refused =
                        assignments.activate(operator = miriam, id = eligible.id, reason = reason, lifetime = lifetime)
                    refused.problem() shouldBe PermissionProblem.Invalid
                }
                val foreign = assignments.activate(
                    operator = second,
                    id = eligible.id,
                    reason = RoleBench.REASON,
                    lifetime = 10.minutes,
                )
                foreign.problem() shouldBe PermissionProblem.Unknown
                roles.alarms.shouldBeEmpty()
                val taken = assignments.activate(
                    operator = miriam,
                    id = eligible.id,
                    reason = RoleBench.REASON,
                    lifetime = 10.minutes,
                )
                taken.problem() shouldBe null
                roles.alarms shouldContainExactly listOf("${roles.bench.tenantId}")
                roles.rolesOf(miriam) shouldContainExactly listOf(BIG)
                roles.bench.clock.advance(11.minutes)
                roles.rolesOf(miriam).shouldBeEmpty()
            }
        }
    }

    context("ending a role") {
        test("keeps the last owner") {
            RoleBench.open { roles ->
                val second = roles.person(SECOND)
                val given = roles.give(second, AgentsRoleGrant(PlatformRoles.OWNER)).given()
                val assignments = roles.desk.assignments
                assignments.end(roles.owner, given.id).given()
                val first = roles.bench.within {
                    Assignments(this, roles.bench.tenantId).heldBy(roles.owner.subject, roles.bench.clock.now())
                }
                assignments.end(roles.owner, first.single().id).problem() shouldBe PermissionProblem.LastOwner
            }
        }

        test("takes the roles of a closed account at once") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                roles.give(miriam, AgentsRoleGrant(TELLER)).given()
                roles.bench.execute("update kortex_auth.accounts set state = 'disabled' where id = '${miriam.account}'")
                roles.rolesOf(miriam).shouldBeEmpty()
            }
        }
    }
})
