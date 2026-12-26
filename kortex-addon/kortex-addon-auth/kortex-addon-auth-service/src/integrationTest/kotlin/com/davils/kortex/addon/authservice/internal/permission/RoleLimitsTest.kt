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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.fixture.subjectOf
import com.davils.kortex.addon.authservice.internal.configuration.title
import com.davils.kortex.addon.authservice.internal.token.id
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

private const val MIRIAM: String = "miriam"
private const val READER: String = "reader"
private const val HELPER: String = "helper"
private const val JOINER: String = "joiner"
private const val TYPE: String = "account"
private const val ACCOUNT: String = "a-1"
private val document = PolicyDocument(
    roles = listOf(
        PolicyRole(name = READER, title = "Reader", allow = listOf(AgentsRule(RoleBench.READ))),
        PolicyRole(
            name = HELPER,
            title = "Helper",
            allow = listOf(
                AgentsRule(AdminPermissions.GROUPS_WRITE),
                AgentsRule(AdminPermissions.ASSIGNMENTS_WRITE),
                AgentsRule(RoleBench.READ),
            ),
        ),
        PolicyRole(name = JOINER, title = "Joiner", allow = listOf(AgentsRule(AdminPermissions.GROUPS_WRITE))),
    ),
)

private suspend fun RoleBench.activate(person: Operator, id: Uuid): Outcome<Assignment, PermissionRefusal> =
    desk.assignments.activate(operator = person, id = id, reason = RoleBench.REASON, lifetime = 10.minutes)

class RoleLimitsTest : FunSpec({
    context("an emergency role") {
        test("is taken only from what is ready for it, and ends with it") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                val now = roles.bench.clock.now()
                val eligible = AssignmentKind.Eligible
                val later = AgentsRoleGrant(role = READER, begin = now + 1.hours)
                val waiting = roles.give(to = miriam, grant = later, kind = eligible).given()
                val standing = roles.give(to = miriam, grant = AgentsRoleGrant(READER)).given()
                listOf(waiting, standing).forEach { held ->
                    roles.activate(miriam, held.id).problem() shouldBe PermissionProblem.Unknown
                }
                val end = now + 5.minutes
                val short = AgentsRoleGrant(role = READER, end = end)
                val ready = roles.give(to = miriam, grant = short, kind = eligible).given()
                val taken = roles.activate(miriam, ready.id).given()
                taken.grant.end shouldBe end
            }
        }
    }

    context("a role that waits for a second administrator") {
        test("is not taken before, and can be withdrawn") {
            RoleBench.open { roles ->
                val careful = PolicyRole(name = READER, title = "Reader", isApprovalRequired = true)
                roles.publish(PolicyDocument(roles = listOf(careful)))
                val miriam = roles.person(MIRIAM)
                val grant = AgentsRoleGrant(READER)
                val waiting = roles.give(to = miriam, grant = grant, kind = AssignmentKind.Eligible).given()
                waiting.state shouldBe AssignmentState.Pending
                roles.activate(miriam, waiting.id).problem() shouldBe PermissionProblem.Unknown
                val withdrawn = roles.desk.assignments.end(roles.owner, waiting.id)
                withdrawn.problem() shouldBe null
            }
        }
    }

    context("the organization") {
        test("has an end") {
            RoleBench.open { roles ->
                roles.bench.execute(
                    "insert into kortex_auth.units (tenant, id, name, created_at, updated_at) " +
                        "select '${roles.bench.tenantId}', 'u' || n, 'Unit', now(), now() " +
                        "from generate_series(1, 10000) n",
                )
                val unit = OrganizationUnit(id = "last", parent = null, name = "Last")
                val added = roles.desk.units.put(roles.owner, unit)
                added.failureOrNull()?.details shouldBe listOf("units")
            }
        }
    }

    context("ending a role") {
        test("is refused to a stranger and for the last owner, not for the others") {
            RoleBench.open { roles ->
                val assignments = roles.desk.assignments
                val miriam = roles.person(MIRIAM)
                val end = roles.bench.clock.now() + 1.hours
                val owning = AgentsRoleGrant(PlatformRoles.OWNER)
                val eligible = roles.give(to = miriam, grant = owning, kind = AssignmentKind.Eligible).given()
                val limited = roles.give(miriam, owning.copy(end = end)).given()
                val auditing = roles.give(miriam, AgentsRoleGrant(PlatformRoles.AUDITOR)).given()
                val stranger = roles.person("jonas")
                assignments.end(stranger, auditing.id).problem() shouldBe PermissionProblem.NotAllowed
                listOf(eligible, limited, auditing).forEach { held ->
                    assignments.end(roles.owner, held.id).problem() shouldBe null
                    assignments.end(roles.owner, held.id).problem() shouldBe PermissionProblem.Unknown
                }
                assignments.end(roles.owner, Uuid.random()).problem() shouldBe PermissionProblem.Unknown
            }
        }
    }

    context("a role for one resource") {
        test("lets its holder give no more than that resource") {
            RoleBench.open { roles ->
                roles.publish(document)
                val helping = roles.person(HELPER)
                val miriam = roles.person(MIRIAM)
                roles.give(helping, AgentsRoleGrant(role = HELPER, type = TYPE, resource = ACCOUNT)).given()
                mapOf(
                    AgentsRoleGrant(role = READER, type = TYPE, resource = ACCOUNT) to null,
                    AgentsRoleGrant(role = READER, type = TYPE, resource = "a-2") to PermissionProblem.NotAllowed,
                    AgentsRoleGrant(role = READER, type = TYPE) to PermissionProblem.NotAllowed,
                    AgentsRoleGrant(role = READER) to PermissionProblem.NotAllowed,
                ).forEach { (grant, problem) ->
                    roles.give(to = miriam, grant = grant, by = helping).problem() shouldBe problem
                }
            }
        }
    }

    context("a group") {
        test("with a role is joined by nobody on their own, nor through somebody who may not give the role") {
            RoleBench.open { roles ->
                roles.publish(document)
                val groups = roles.desk.groups
                val joining = roles.person(JOINER)
                val miriam = roles.person(MIRIAM)
                roles.give(joining, AgentsRoleGrant(JOINER)).given()
                val plain = groups.add(roles.owner, "Plain").given()
                val given = groups.add(roles.owner, "Given").given()
                roles.give(to = subjectOf(given.id), grant = AgentsRoleGrant(READER)).given()
                groups.join(operator = roles.owner, id = plain.id, account = roles.owner.account).given()
                val own = groups.join(operator = roles.owner, id = given.id, account = roles.owner.account)
                own.problem() shouldBe PermissionProblem.Own
                val foreign = groups.join(operator = joining, id = given.id, account = miriam.account)
                foreign.problem() shouldBe PermissionProblem.NotAllowed
                groups.join(operator = joining, id = plain.id, account = miriam.account).given()
                groups.join(operator = roles.owner, id = given.id, account = miriam.account).given()
            }
        }
    }
})
