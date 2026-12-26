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

package com.davils.kortex.addon.authservice.internal.web.admin

import com.davils.kortex.addon.authguard.api.model.AgentsAttribute
import com.davils.kortex.addon.authguard.api.model.AgentsAttributeKind
import com.davils.kortex.addon.authguard.api.model.AgentsPermission
import com.davils.kortex.addon.authservice.api.admin.model.AdminCondition
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicy
import com.davils.kortex.addon.authservice.api.admin.model.AdminPolicyChange
import com.davils.kortex.addon.authservice.api.admin.model.AdminRole
import com.davils.kortex.addon.authservice.api.admin.model.AdminRule
import com.davils.kortex.addon.authservice.internal.permission.PolicyDocument
import com.davils.kortex.addon.authservice.internal.permission.PolicyRole
import com.davils.kortex.addon.authservice.internal.permission.PolicyVersion
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Instant

private const val TELLER: String = "teller"
private const val REFUND: String = "payment.refund"
private const val REASON: String = "Ticket 4711"
private const val TITLE: String = "Teller"
private const val READER: String = "reader"
private const val AMOUNT: String = "amount"
private const val KIND: String = "number"
private const val MINUTES: Int = 30
private val at: Instant = Instant.fromEpochSeconds(1_800_000_000)

private fun written(document: PolicyDocument): AdminPolicy = PolicyForms.write(
    PolicyVersion(version = 1, document = document, author = "user:a", reason = REASON, at = at),
)

class PolicyFormsTest : FunSpec({
    context("a policy in the forms of the admin API") {
        test("is read as it was written") {
            val condition = AdminCondition(
                kind = KIND,
                name = AMOUNT,
                values = listOf("a"),
                least = "1",
                most = "2",
            )
            val rules = listOf(
                AdminRule(permission = REFUND),
                AdminRule(permission = REFUND, conditions = listOf(condition)),
            )
            val role = AdminRole(
                name = TELLER,
                title = TITLE,
                description = "Pays back",
                includes = listOf(READER),
                allow = rules,
                deny = rules,
                isApprovalRequired = true,
                emergencyMinutes = MINUTES,
            )
            val change = AdminPolicyChange(
                base = 0,
                roles = listOf(role),
                reason = REASON,
                exclusions = listOf(listOf(TELLER, READER)),
                probingUntil = at,
            )
            val told = written(PolicyForms.read(change))
            told.roles shouldBe listOf(role)
            told.exclusions shouldBe change.exclusions
            told.probingUntil shouldBe at
        }

        test("needs no more of a role than its names") {
            val change = AdminPolicyChange(
                base = 0,
                roles = listOf(AdminRole(name = TELLER, title = TITLE)),
                reason = REASON,
            )
            val read = PolicyForms.read(change)
            read.exclusions.shouldBeEmpty()
            read.roles.single() shouldBe PolicyRole(name = TELLER, title = TITLE)
        }

        test("shows the attributes of a permission") {
            val attributes = listOf(AgentsAttribute(name = AMOUNT, kind = AgentsAttributeKind(KIND)))
            val bare = AgentsPermission(name = REFUND, title = "Refund", isCritical = false)
            PolicyForms.permission(bare).attributes shouldBe null
            val full = AgentsPermission(name = REFUND, title = "Refund", isCritical = true, attributes = attributes)
            val told = PolicyForms.permission(full).attributes.shouldNotBeNull()
            val shown = told.single()
            shown.name shouldBe AMOUNT
            shown.kind.value shouldBe KIND
        }
    }
})
