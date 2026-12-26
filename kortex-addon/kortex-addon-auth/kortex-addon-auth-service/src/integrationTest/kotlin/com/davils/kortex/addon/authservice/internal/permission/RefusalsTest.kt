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
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.fixture.subjectOf
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

private const val TELLER: String = "teller"
private const val GUARD: String = "guard"
private const val BIG: String = "big"
private const val NORTH: String = "north"
private const val MIRIAM: String = "miriam"
private const val TELLERS: String = "Tellers"
private const val OTHERS: String = "Others"
private const val ACCOUNT: String = "account"
private const val LONG: Int = 1_001
private const val SERVICE: String = "spiffe://acme/payment"
private val teller = PolicyRole(name = TELLER, title = "Teller", allow = listOf(AgentsRule(RoleBench.REFUND)))
private val guard = PolicyRole(name = GUARD, title = "Guard", deny = listOf(AgentsRule(RoleBench.REFUND)))
private val big = PolicyRole(name = BIG, title = "Big", allow = teller.allow, isApprovalRequired = true)
private val document = PolicyDocument(listOf(teller, guard, big))

private suspend fun RoleBench.taken(
    by: Operator,
    id: Uuid,
    lifetime: Duration = 1.minutes,
    reason: String = RoleBench.REASON,
): PermissionProblem? {
    val taken = desk.assignments.activate(operator = by, id = id, reason = reason, lifetime = lifetime)
    return taken.problem()
}

private suspend fun RoleBench.tried(operator: Operator, wanted: NewAssignment): PermissionProblem? =
    desk.assignments.add(operator, wanted).problem()

class RefusalsTest : FunSpec({
    context("somebody without a role") {
        test("changes nothing, and neither does an owner who signed in with a password only") {
            RoleBench.open { roles ->
                roles.publish(document)
                val desk = roles.desk
                val miriam = roles.person(MIRIAM)
                val group = desk.groups.add(roles.owner, TELLERS).given()
                desk.groups.join(operator = roles.owner, id = group.id, account = miriam.account).given()
                desk.units.put(roles.owner, OrganizationUnit(id = NORTH, parent = null, name = NORTH)).given()
                val held = roles.give(miriam, AgentsRoleGrant(TELLER)).given()
                val pending = roles.give(miriam, AgentsRoleGrant(BIG)).given()
                val weak = Operator(
                    account = roles.owner.account,
                    assurance = Assurance.Single,
                    authenticatedAt = roles.owner.authenticatedAt,
                    network = null,
                )
                val changes = listOf<suspend (Operator) -> Outcome<*, PermissionRefusal>>(
                    { by -> desk.groups.add(by, OTHERS) },
                    { by -> desk.groups.rename(operator = by, id = group.id, name = OTHERS) },
                    { by -> desk.groups.remove(by, group.id) },
                    { by -> desk.groups.join(operator = by, id = group.id, account = roles.owner.account) },
                    { by -> desk.groups.leave(operator = by, id = group.id, account = miriam.account) },
                    { by -> desk.units.put(by, OrganizationUnit(id = NORTH, parent = null, name = "a")) },
                    { by -> desk.units.remove(by, NORTH) },
                    { by -> desk.assignments.end(by, held.id) },
                    { by -> desk.assignments.decide(operator = by, id = pending.id, isApproved = false) },
                    { by ->
                        desk.policies.publish(operator = by, base = 1, document = document, reason = RoleBench.REASON)
                    },
                )
                changes.forEachIndexed { index, change ->
                    withClue(index) {
                        change(miriam).problem() shouldBe PermissionProblem.NotAllowed
                        change(weak).problem() shouldBe PermissionProblem.Weak
                    }
                }
            }
        }
    }

    context("a group") {
        test("needs a free name, and has to be there") {
            RoleBench.open { roles ->
                val groups = roles.desk.groups
                val owner = roles.owner
                val nobody = Uuid.random()
                val group = groups.add(owner, TELLERS).given()
                groups.add(owner, TELLERS).problem() shouldBe PermissionProblem.Taken
                listOf(" ", "a".repeat(LONG)).forEach { name ->
                    groups.add(owner, name).problem() shouldBe PermissionProblem.Invalid
                }
                val renamed = groups.rename(operator = owner, id = group.id, name = "Clerks").given()
                renamed.name shouldBe "Clerks"
                val unknown = listOf(
                    groups.rename(operator = owner, id = nobody, name = OTHERS),
                    groups.remove(owner, nobody),
                    groups.join(operator = owner, id = nobody, account = owner.account),
                    groups.join(operator = owner, id = group.id, account = nobody),
                    groups.leave(operator = owner, id = group.id, account = owner.account),
                )
                unknown.forEach { refused -> refused.problem() shouldBe PermissionProblem.Unknown }
            }
        }

        test("gives nobody a role on the way in, and takes no ban on the way out") {
            RoleBench.open { roles ->
                val clerk = PolicyRole(
                    name = "clerk",
                    title = "Clerk",
                    allow = listOf(AgentsRule(AdminPermissions.GROUPS_WRITE)),
                )
                roles.publish(document.copy(roles = document.roles + clerk))
                val groups = roles.desk.groups
                val miriam = roles.person(MIRIAM)
                val tom = roles.person("tom")
                roles.give(tom, AgentsRoleGrant("clerk")).given()
                val group = groups.add(roles.owner, TELLERS).given()
                roles.give(to = subjectOf(group.id), grant = AgentsRoleGrant(TELLER)).given()
                val joining = groups.join(operator = tom, id = group.id, account = miriam.account)
                joining.problem() shouldBe PermissionProblem.NotAllowed
                val own = groups.join(operator = roles.owner, id = group.id, account = roles.owner.account)
                own.problem() shouldBe PermissionProblem.Own
                val banned = groups.add(roles.owner, "Banned").given()
                groups.join(operator = roles.owner, id = banned.id, account = miriam.account).given()
                roles.give(to = subjectOf(banned.id), grant = AgentsRoleGrant(GUARD)).given()
                val leaving = groups.leave(operator = tom, id = banned.id, account = miriam.account)
                leaving.problem() shouldBe PermissionProblem.Beyond
                groups.remove(tom, banned.id).problem() shouldBe PermissionProblem.Beyond
                groups.leave(operator = roles.owner, id = banned.id, account = miriam.account).given()
            }
        }

        test("does not bring anybody a role that needs an approval by now") {
            RoleBench.open { roles ->
                roles.publish(document)
                val groups = roles.desk.groups
                val miriam = roles.person(MIRIAM)
                val group = groups.add(roles.owner, TELLERS).given()
                roles.give(to = subjectOf(group.id), grant = AgentsRoleGrant(TELLER)).given()
                val guarded = document.copy(roles = listOf(teller.copy(isApprovalRequired = true), guard, big))
                roles.publish(guarded)
                val joining = groups.join(operator = roles.owner, id = group.id, account = miriam.account)
                joining.problem() shouldBe PermissionProblem.Invalid
            }
        }
    }

    context("a unit") {
        test("has a name and a place in the tree, and stays while somebody uses it") {
            RoleBench.open { roles ->
                val units = roles.desk.units
                val north = OrganizationUnit(id = NORTH, parent = null, name = NORTH)
                units.put(roles.owner, north).given()
                units.put(roles.owner, OrganizationUnit(id = "kiel", parent = NORTH, name = "Kiel")).given()
                val wrong = listOf(
                    OrganizationUnit(id = "two words", parent = null, name = NORTH),
                    OrganizationUnit(id = "a", parent = null, name = " "),
                    OrganizationUnit(id = "a", parent = null, name = "a".repeat(LONG)),
                    OrganizationUnit(id = "a", parent = "nowhere", name = "a"),
                    OrganizationUnit(id = NORTH, parent = "kiel", name = NORTH),
                )
                wrong.forEach { unit -> units.put(roles.owner, unit).problem() shouldBe PermissionProblem.Invalid }
                units.remove(roles.owner, "nowhere").problem() shouldBe PermissionProblem.Unknown
                units.remove(roles.owner, NORTH).problem() shouldBe PermissionProblem.InUse
                units.put(roles.owner, OrganizationUnit(id = "kiel", parent = null, name = "Kiel")).given()
                units.remove(roles.owner, NORTH).given()
            }
        }
    }

    context("a role") {
        test("is only given in a form that says what it is for") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                val grant = AgentsRoleGrant(TELLER)
                val service = Subject(SubjectKind.Service, SERVICE)
                val plain = NewAssignment(
                    subject = miriam.subject,
                    kind = AssignmentKind.Standing,
                    grant = grant,
                    reason = RoleBench.REASON,
                )
                val invalid = listOf(
                    plain.copy(reason = " "),
                    plain.copy(reason = "a".repeat(LONG)),
                    plain.copy(kind = AssignmentKind.Emergency),
                    plain.copy(subject = service, kind = AssignmentKind.Eligible),
                    plain.copy(grant = grant.copy(type = " ")),
                    plain.copy(grant = grant.copy(type = "a".repeat(LONG))),
                    plain.copy(grant = grant.copy(type = ACCOUNT, resource = " ")),
                    plain.copy(grant = grant.copy(type = ACCOUNT, resource = "a".repeat(LONG))),
                )
                invalid.forEach { wanted ->
                    roles.tried(roles.owner, wanted) shouldBe PermissionProblem.Invalid
                }
                roles.bench.execute("update kortex_auth.accounts set state = 'disabled' where id = '${miriam.account}'")
                val strangers = listOf(
                    miriam.subject,
                    Subject(SubjectKind.Group, "nobody"),
                    subjectOf(Uuid.random()),
                    Subject(SubjectKind.Service, "spiffe://"),
                    Subject(SubjectKind.Service, "spiffe://${"a".repeat(LONG)}"),
                )
                strangers.forEach { subject ->
                    roles.tried(roles.owner, plain.copy(subject = subject)) shouldBe PermissionProblem.Unknown
                }
                val limited = grant.copy(type = ACCOUNT, resource = "a-1")
                roles.tried(roles.owner, plain.copy(subject = service, grant = limited)) shouldBe null
            }
        }

        test("that waits is refused by anybody, but not agreed to once it cannot be any more") {
            RoleBench.open { roles ->
                roles.publish(document)
                val miriam = roles.person(MIRIAM)
                val second = roles.person("second")
                roles.give(second, AgentsRoleGrant(PlatformRoles.OWNER)).given()
                val assignments = roles.desk.assignments
                val first = roles.give(miriam, AgentsRoleGrant(BIG)).given()
                val refused = assignments.decide(operator = roles.owner, id = first.id, isApproved = false)
                val state = refused.given().state
                state shouldBe AssignmentState.Refused
                assignments.end(roles.owner, first.id).problem() shouldBe PermissionProblem.Unknown
                assignments.end(roles.owner, Uuid.random()).problem() shouldBe PermissionProblem.Unknown
                val nobody = assignments.decide(operator = second, id = Uuid.random(), isApproved = true)
                nobody.problem() shouldBe PermissionProblem.Unknown
                val waiting = roles.give(miriam, AgentsRoleGrant(BIG)).given()
                val own = assignments.decide(operator = miriam, id = waiting.id, isApproved = true)
                own.problem() shouldBe PermissionProblem.NotAllowed
                roles.bench.execute("update kortex_auth.accounts set state = 'disabled' where id = '${miriam.account}'")
                val gone = assignments.decide(operator = second, id = waiting.id, isApproved = true)
                gone.problem() shouldBe PermissionProblem.Unknown
            }
        }

        test("that forbids is not taken away by whom it forbids") {
            RoleBench.open { roles ->
                roles.publish(document)
                val helper = roles.person("helper")
                val miriam = roles.person(MIRIAM)
                roles.give(helper, AgentsRoleGrant(PlatformRoles.HELPDESK)).given()
                val banned = roles.give(miriam, AgentsRoleGrant(GUARD)).given()
                val ending = roles.desk.assignments.end(helper, banned.id)
                ending.problem() shouldBe PermissionProblem.NotAllowed
                val assignments = roles.desk.assignments
                assignments.end(roles.owner, banned.id).given()
            }
        }

        test("for an emergency is not taken with a weak login, for ever or before its time") {
            RoleBench.open { roles ->
                roles.publish(document)
                val now = roles.bench.clock.now()
                val miriam = roles.person(MIRIAM)
                val weak = Operator(
                    account = miriam.account,
                    assurance = Assurance.Single,
                    authenticatedAt = now,
                    network = null,
                )
                val kind = AssignmentKind.Eligible
                val ready = roles.give(to = miriam, grant = AgentsRoleGrant(TELLER), kind = kind).given()
                roles.taken(weak, ready.id) shouldBe PermissionProblem.Weak
                roles.taken(by = miriam, id = ready.id, lifetime = Duration.ZERO) shouldBe PermissionProblem.Invalid
                roles.taken(by = miriam, id = ready.id, reason = "a".repeat(LONG)) shouldBe PermissionProblem.Invalid
                val later = AgentsRoleGrant(role = TELLER, begin = now + 1.hours)
                val early = roles.give(to = miriam, grant = later, kind = kind).given()
                roles.taken(miriam, early.id) shouldBe PermissionProblem.Unknown
                val standing = roles.give(miriam, AgentsRoleGrant(GUARD)).given()
                roles.taken(miriam, standing.id) shouldBe PermissionProblem.Unknown
                roles.taken(miriam, ready.id) shouldBe null
            }
        }
    }

    context("the policy") {
        test("counts a longer emergency or a longer trial as more than its author has") {
            RoleBench.open { roles ->
                val now = roles.bench.clock.now()
                val author = PolicyRole(
                    name = "author",
                    title = "Author",
                    allow = listOf(AgentsRule(AdminPermissions.POLICY_WRITE)),
                )
                val first = PolicyDocument(roles = listOf(author, teller, big), probingUntil = now + 1.days)
                roles.publish(first)
                val writer = roles.person("writer")
                roles.give(writer, AgentsRoleGrant("author")).given()
                val longer = teller.copy(emergencyMinutes = 120)
                val changes = mapOf(
                    first.copy(roles = listOf(author, longer, big)) to PermissionProblem.Beyond,
                    first.copy(probingUntil = now + 2.days) to PermissionProblem.Beyond,
                    first.copy(roles = listOf(author, teller, big), exclusions = listOf(setOf(TELLER, BIG))) to null,
                )
                changes.forEach { (next, problem) ->
                    val published = roles.desk.policies.publish(
                        operator = writer,
                        base = 1,
                        document = next,
                        reason = RoleBench.REASON,
                    )
                    published.problem() shouldBe problem
                }
                val inner = PolicyRole(name = "both", title = "Both", includes = listOf(TELLER, BIG))
                val broken = first.copy(
                    roles = listOf(author, teller, big, inner),
                    exclusions = listOf(setOf(TELLER, BIG)),
                )
                val refused = roles.desk.policies.publish(
                    operator = roles.owner,
                    base = 2,
                    document = broken,
                    reason = "a".repeat(LONG),
                )
                refused.problem() shouldBe PermissionProblem.Invalid
                val excluded = roles.desk.policies.publish(
                    operator = roles.owner,
                    base = 2,
                    document = broken,
                    reason = RoleBench.REASON,
                )
                excluded.problem() shouldBe PermissionProblem.Excluded
            }
        }
    }

    context("the rights of a subject") {
        test("are empty for nobody, and those of an app or a group for them") {
            RoleBench.open { roles ->
                roles.publish(document)
                val service = Subject(SubjectKind.Service, SERVICE)
                roles.give(to = service, grant = AgentsRoleGrant(TELLER)).given()
                val groups = roles.desk.groups
                val group = groups.add(roles.owner, TELLERS).given()
                val now = roles.bench.clock.now()
                val rights = roles.bench.within {
                    val reader = RightsReader(this, roles.bench.tenantId)
                    val subjects = listOf(Subject(SubjectKind.User, "nobody"), subjectOf(group.id), service)
                    subjects.map { subject -> reader.rightsOf(subject, now) }
                }
                rights.forEach { found -> found.groups.shouldBeEmpty() }
                rights.map { found -> found.grants.size } shouldBe listOf(0, 0, 1)
            }
        }
    }
})
