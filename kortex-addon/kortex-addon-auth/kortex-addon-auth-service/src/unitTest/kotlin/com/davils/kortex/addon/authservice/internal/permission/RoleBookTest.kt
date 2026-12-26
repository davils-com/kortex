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

import com.davils.kortex.addon.authservice.internal.configuration.title
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

private const val HELPER: String = "helper"
private const val LEADER: String = "leader"
private const val GONE: String = "gone"
private const val SHORT: Int = 15
private val roles: List<PolicyRole> = listOf(
    PolicyRole(name = HELPER, title = "Helper", isApprovalRequired = true, emergencyMinutes = SHORT),
    PolicyRole(name = LEADER, title = "Leader", includes = listOf(HELPER)),
)
private val book: RoleBook = RoleBook(
    version = PolicyVersion(
        version = 1,
        document = PolicyDocument(roles),
        author = "ada",
        reason = "a",
        at = Instant.fromEpochSeconds(1_800_000_000),
    ),
    units = emptyList(),
)

class RoleBookTest : FunSpec({
    context("a role that contains another one") {
        test("is as careful as the role inside of it") {
            listOf(HELPER, LEADER).forEach { role ->
                book.isApprovalRequired(role) shouldBe true
                book.emergencyOf(role) shouldBe SHORT.minutes
            }
        }
    }

    context("a role that left the policy") {
        test("has no limits of its own") {
            book.isApprovalRequired(GONE) shouldBe false
            book.emergencyOf(GONE) shouldBe 1.hours
            book.allows(GONE) shouldBe emptyList()
        }
    }
})
