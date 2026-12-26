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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authservice.internal.permission

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid

private const val REFUND: String = "payment.refund"
private const val VOID: String = "payment.void"
private const val TELLER: String = "teller"
private const val GUARD: String = "guard"
private const val SMALL: String = "small"
private const val ALL: String = "all"
private const val ACCOUNT: String = "account"
private const val NORTH: String = "north"
private const val KIEL: String = "kiel"
private val start: Instant = Instant.fromEpochSeconds(1_800_000_000)
private val small: AgentsCondition = AgentsCondition(kind = "number", name = "amount", most = "100")
private val operator: Operator =
    Operator(account = Uuid.NIL, assurance = Assurance.Multiple, authenticatedAt = start, network = null)
private val roles: List<PolicyRole> = listOf(
    PolicyRole(name = TELLER, title = "Teller", allow = listOf(AgentsRule(REFUND), AgentsRule("orders.*"))),
    PolicyRole(name = SMALL, title = "Small", allow = listOf(AgentsRule(REFUND, listOf(small)))),
    PolicyRole(name = ALL, title = "All", allow = listOf(AgentsRule("*"))),
    PolicyRole(name = GUARD, title = "Guard", deny = listOf(AgentsRule(VOID))),
)
private val book: RoleBook = RoleBook(
    PolicyVersion(version = 1, document = PolicyDocument(roles), author = "ada", reason = "a", at = start),
    listOf(
        OrganizationUnit(id = NORTH, parent = null, name = "North"),
        OrganizationUnit(id = KIEL, parent = NORTH, name = "Kiel"),
    ),
)

private fun authority(grants: List<AgentsRoleGrant>): Authority =
    Authority(operator = operator, evaluator = book.evaluator, grants = grants, at = start)

private fun Authority.isEnough(rule: AgentsRule): Boolean {
    val beyond = beyond(rules = listOf(rule), except = emptyList())
    return beyond.isEmpty()
}

private fun isHeld(rule: AgentsRule, grant: AgentsRoleGrant): Boolean = authority(listOf(grant)).isEnough(rule)

private suspend fun reach(held: AgentsRoleGrant, vararg scopes: AgentsRoleGrant?): List<Boolean> {
    val authority = authority(listOf(held))
    return scopes.map { scope -> authority.isAllowed(REFUND, scope) }
}

class AuthorityTest : FunSpec({
    context("what somebody may give") {
        test("is what their roles allow, as a name, a group of names or everything") {
            val teller = AgentsRoleGrant(TELLER)
            isHeld(AgentsRule(REFUND), teller) shouldBe true
            isHeld(AgentsRule(REFUND, listOf(small)), teller) shouldBe true
            isHeld(AgentsRule("orders.cancel"), teller) shouldBe true
            isHeld(AgentsRule("orders.*"), teller) shouldBe true
            isHeld(AgentsRule(VOID), teller) shouldBe false
            isHeld(AgentsRule("payment.*"), teller) shouldBe false
            isHeld(AgentsRule("*"), teller) shouldBe false
            isHeld(AgentsRule("*"), AgentsRoleGrant(ALL)) shouldBe true
        }

        test("keeps the conditions they have themselves") {
            isHeld(AgentsRule(REFUND, listOf(small)), AgentsRoleGrant(SMALL)) shouldBe true
            isHeld(AgentsRule(REFUND), AgentsRoleGrant(SMALL)) shouldBe false
        }

        test("is nothing that touches what is forbidden to them") {
            val both = authority(listOf(AgentsRoleGrant(ALL), AgentsRoleGrant(GUARD)))
            both.isEnough(AgentsRule(REFUND)) shouldBe true
            both.isEnough(AgentsRule(VOID)) shouldBe false
            both.isEnough(AgentsRule("payment.*")) shouldBe false
            val own = listOf(AgentsRule(VOID))
            both.beyond(rules = own, except = own) shouldBe emptyList()
        }

        test("counts only while the role does") {
            val rule = AgentsRule(REFUND)
            val later = start + 1.hours
            isHeld(rule, AgentsRoleGrant(role = TELLER, begin = later)) shouldBe false
            isHeld(rule, AgentsRoleGrant(role = TELLER, end = start)) shouldBe false
            val current = authority(listOf(AgentsRoleGrant(role = TELLER, begin = start, end = later)))
            val ends = mapOf(later to true, later - 1.hours to true, later + 1.hours to false, null to false)
            ends.forEach { (end, isInside) ->
                val scope = AgentsRoleGrant(role = TELLER, end = end)
                val beyond = current.beyond(rules = listOf(rule), except = emptyList(), scope = scope)
                withClue(end ?: "for ever") { beyond.isEmpty() shouldBe isInside }
            }
            current.isEnough(rule) shouldBe false
        }
    }

    context("a role for a part of the tenant") {
        test("reaches what is inside of that part and nothing else") {
            val north = AgentsRoleGrant(role = TELLER, unit = NORTH)
            val kiel = AgentsRoleGrant(role = TELLER, unit = KIEL)
            val whole = AgentsRoleGrant(TELLER)
            reach(north, kiel, whole, null) shouldBe listOf(true, false, false)
            reach(kiel, north) shouldBe listOf(false)
            val typed = AgentsRoleGrant(role = TELLER, type = ACCOUNT)
            val single = AgentsRoleGrant(role = TELLER, type = ACCOUNT, resource = "a-1")
            val foreign = AgentsRoleGrant(role = TELLER, type = "card")
            reach(typed, single, foreign, null) shouldBe listOf(true, false, false)
            reach(single, typed, single, null) shouldBe listOf(false, true, false)
            reach(whole, null) shouldBe listOf(true)
        }
    }
})
