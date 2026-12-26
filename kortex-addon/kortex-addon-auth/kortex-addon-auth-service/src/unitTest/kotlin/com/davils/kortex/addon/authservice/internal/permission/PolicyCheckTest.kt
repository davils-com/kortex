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

import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val REFUND: String = "payment.refund"
private const val TELLER: String = "teller"
private const val LONG: Int = 1_001
private const val MANY: Int = 501
private const val DAY: Int = 1_440
private val start: Instant = Instant.fromEpochSeconds(1_800_000_000)
private val teller: PolicyRole = PolicyRole(name = TELLER, title = "Teller", allow = listOf(AgentsRule(REFUND)))
private val check: PolicyCheck = PolicyCheck(setOf(REFUND, "payment.read"))

private suspend fun problems(document: PolicyDocument): List<String> = check.problems(document, start)

private suspend fun problem(role: PolicyRole): List<String> {
    val found = problems(PolicyDocument(listOf(role)))
    return found.map { place -> place.removePrefix("roles.${role.name}.") }
}

private suspend fun problem(probing: Duration): List<String> = problems(PolicyDocument(probingUntil = start + probing))

class PolicyCheckTest : FunSpec({
    context("a policy") {
        test("may use what it knows") {
            val readable = AgentsCondition(kind = "owner")
            val good = listOf(
                teller,
                teller.copy(description = "Pays back", emergencyMinutes = DAY),
                teller.copy(allow = listOf(AgentsRule("*"), AgentsRule("payment.*", listOf(readable)))),
                teller.copy(includes = listOf(PlatformRoles.AUDITOR)),
            )
            good.forEach { role -> withClue("$role") { problem(role).shouldBeEmpty() } }
            listOf(1.seconds, 14.days).forEach { probing -> problem(probing).shouldBeEmpty() }
        }

        test("names every part of a role that is wrong") {
            val moon = AgentsCondition(kind = "moon")
            val owner = AgentsCondition(kind = "owner")
            val wrong = mapOf(
                teller.copy(name = "Teller") to "name",
                teller.copy(name = "platform.teller") to "name",
                teller.copy(title = " ") to "title",
                teller.copy(title = "a".repeat(LONG)) to "title",
                teller.copy(description = "a".repeat(LONG)) to "rules",
                teller.copy(allow = List(MANY) { AgentsRule(REFUND) }) to "rules",
                teller.copy(includes = listOf("nobody")) to "includes",
                teller.copy(includes = List(MANY) { TELLER }) to "includes",
                teller.copy(emergencyMinutes = 0) to "emergencyMinutes",
                teller.copy(emergencyMinutes = DAY + 1) to "emergencyMinutes",
                teller.copy(deny = listOf(AgentsRule("payment"))) to "rules.payment",
                teller.copy(deny = listOf(AgentsRule("orders.*"))) to "rules.orders.*",
                teller.copy(allow = listOf(AgentsRule(REFUND, listOf(moon)))) to "rules.$REFUND",
                teller.copy(allow = listOf(AgentsRule(REFUND, List(MANY) { owner }))) to "rules.$REFUND",
            )
            wrong.forEach { (role, part) ->
                withClue(part) { problem(role) shouldContainExactlyInAnyOrder listOf(part) }
            }
        }

        test("is bounded as a whole") {
            listOf(0.seconds, 15.days).forEach { probing ->
                problem(probing) shouldContainExactlyInAnyOrder listOf("probingUntil")
            }
            problems(PolicyDocument(listOf(teller, teller))) shouldContainExactlyInAnyOrder listOf("roles.$TELLER")
            val many = List(MANY) { number -> teller.copy(name = "r$number") }
            problems(PolicyDocument(many)) shouldContainExactlyInAnyOrder listOf("roles")
            val pair = setOf(TELLER, PlatformRoles.AUDITOR)
            val crowded = PolicyDocument(listOf(teller), List(MANY) { pair })
            problems(crowded) shouldContainExactlyInAnyOrder listOf("roles")
            listOf(setOf(TELLER), setOf(TELLER, "nobody")).forEach { exclusion ->
                val broken = PolicyDocument(listOf(teller), listOf(exclusion))
                problems(broken) shouldContainExactlyInAnyOrder listOf("exclusions")
            }
        }
    }
})
