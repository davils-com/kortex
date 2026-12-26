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
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.fixture.subjectOf
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration.Companion.days

private const val TELLER: String = "teller"
private const val READER: String = "reader"
private const val AUTHOR: String = "author"
private const val LAST: Long = 3
private const val RIVALS: Int = 6

private fun roleOf(name: String, vararg allow: String): PolicyRole =
    PolicyRole(name = name, title = name, allow = allow.map { permission -> AgentsRule(permission) })

private val teller = PolicyDocument(listOf(roleOf(TELLER, RoleBench.REFUND)))

class PoliciesTest : FunSpec({
    context("a policy") {
        test("changes by versions and can be brought back") {
            RoleBench.open { roles ->
                roles.publish(teller) shouldBe 1
                roles.publish(PolicyDocument()) shouldBe 2
                val restored = roles.desk.policies.restore(
                    operator = roles.owner,
                    base = 2,
                    version = 1,
                    reason = RoleBench.REASON,
                )
                restored.given().version shouldBe LAST
                restored.given().document shouldBe teller
                val unknown = roles.desk.policies.restore(
                    operator = roles.owner,
                    base = LAST,
                    version = 9,
                    reason = RoleBench.REASON,
                )
                unknown.problem() shouldBe PermissionProblem.Unknown
            }
        }

        test("is changed by one of many at the same time") {
            RoleBench.open { roles ->
                val outcomes = coroutineScope {
                    val running = List(RIVALS) {
                        async {
                            roles.desk.policies.publish(
                                operator = roles.owner,
                                base = 0,
                                document = teller,
                                reason = RoleBench.REASON,
                            )
                        }
                    }
                    running.awaitAll()
                }
                outcomes.count { outcome -> outcome.problem() == null } shouldBe 1
                outcomes.count { outcome -> outcome.problem() == PermissionProblem.Stale } shouldBe RIVALS - 1
            }
        }

        test("is refused with the places that are wrong") {
            RoleBench.open { roles ->
                val broken = AgentsRule(RoleBench.READ, listOf(AgentsCondition(kind = "moon")))
                val wrong = PolicyDocument(
                    roles = listOf(
                        roleOf("platform.owner", RoleBench.READ),
                        roleOf("typo", "payment.refnd"),
                        PolicyRole(name = "lost", title = "Lost", includes = listOf("nobody")),
                        PolicyRole(name = "moon", title = "Moon", allow = listOf(broken), emergencyMinutes = 0),
                    ),
                    exclusions = listOf(setOf("moon")),
                    probingUntil = roles.bench.clock.now() + 60.days,
                )
                val policies = roles.desk.policies
                val refused = policies.publish(operator = roles.owner, base = 0, document = wrong, reason = "")
                val failure = refused.shouldBeInstanceOf<Outcome.Failure<PermissionRefusal>>().failure
                failure.details shouldContainExactlyInAnyOrder listOf(
                    "reason",
                    "exclusions",
                    "probingUntil",
                    "roles.platform.owner.name",
                    "roles.typo.rules.payment.refnd",
                    "roles.lost.includes",
                    "roles.moon.emergencyMinutes",
                    "roles.moon.rules.payment.read",
                )
            }
        }

        test("gives its author nothing they do not have") {
            RoleBench.open { roles ->
                val writing = roleOf(AUTHOR, AdminPermissions.POLICY_WRITE, RoleBench.READ)
                val guarded = roleOf(TELLER, RoleBench.REFUND).copy(isApprovalRequired = true)
                val limited = roleOf("limited", "payment.*").copy(deny = listOf(AgentsRule(RoleBench.REFUND)))
                val document = PolicyDocument(
                    roles = listOf(writing, guarded, limited),
                    exclusions = listOf(setOf(TELLER, AUTHOR)),
                )
                roles.publish(document)
                val author = roles.person("author")
                roles.give(author, AgentsRoleGrant(AUTHOR)).given()
                val changes = listOf(
                    document.copy(roles = listOf(roleOf(AUTHOR, "*"), guarded, limited)),
                    document.copy(roles = listOf(writing, guarded.copy(isApprovalRequired = false), limited)),
                    document.copy(roles = listOf(writing, guarded, limited.copy(deny = emptyList()))),
                    document.copy(exclusions = emptyList()),
                    document.copy(probingUntil = roles.bench.clock.now() + 1.days),
                )
                changes.forEach { change ->
                    val refused = roles.desk.policies.publish(
                        operator = author,
                        base = 1,
                        document = change,
                        reason = RoleBench.REASON,
                    )
                    refused.problem() shouldBe PermissionProblem.Beyond
                }
                val reading = document.copy(roles = document.roles + roleOf(READER, RoleBench.READ))
                roles.publish(reading, by = author) shouldBe 2
            }
        }

        test("keeps a role that somebody has, and no exclusion that somebody breaks") {
            RoleBench.open { roles ->
                val reader = roleOf(READER, RoleBench.READ)
                val both = PolicyDocument(teller.roles + reader)
                roles.publish(both)
                val miriam = roles.person("miriam")
                val groups = roles.desk.groups
                val group = groups.add(roles.owner, "Readers").given()
                groups.join(operator = roles.owner, id = group.id, account = miriam.account).given()
                val readers = subjectOf(group.id)
                roles.give(to = readers, grant = AgentsRoleGrant(READER)).given()
                roles.give(miriam, AgentsRoleGrant(TELLER)).given()
                val refused = mapOf(
                    PolicyDocument(listOf(reader)) to PermissionProblem.InUse,
                    both.copy(exclusions = listOf(setOf(TELLER, READER))) to PermissionProblem.Excluded,
                )
                refused.forEach { (document, problem) ->
                    val outcome = roles.desk.policies.publish(
                        operator = roles.owner,
                        base = 1,
                        document = document,
                        reason = RoleBench.REASON,
                    )
                    outcome.problem() shouldBe problem
                }
            }
        }
    }
})
