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

package com.davils.kortex.addon.authguard.permission

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authguard.api.model.AgentsCondition
import com.davils.kortex.addon.authguard.api.model.AgentsPolicy
import com.davils.kortex.addon.authguard.api.model.AgentsRole
import com.davils.kortex.addon.authguard.api.model.AgentsRoleGrant
import com.davils.kortex.addon.authguard.api.model.AgentsRule
import com.davils.kortex.addon.authguard.fixture.GuardBench
import com.davils.kortex.addon.authguard.fixture.Issuer
import com.davils.krypt.jose.JsonValue
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val DONE: Int = 204
private const val REFUSED: Int = 401
private const val FORBIDDEN: Int = 403
private const val CANCEL: String = "orders.cancel"
private const val CLOSE: String = "orders.close"
private const val USER: String = "user:ada"
private const val ORDER: String = "order"
private const val TELLER: String = "teller"
private const val LIMIT: Long = 100
private const val LAST: Long = 3
private const val AMOUNT: String = "amount"
private val scopes: Map<String, JsonValue> = Issuer.user + ("scope" to JsonValue.Text("orders"))
private val small: AgentsCondition = AgentsCondition(kind = "number", name = AMOUNT, most = "$LIMIT")

private fun policyOf(version: Long, vararg rules: AgentsRule): AgentsPolicy = AgentsPolicy(
    version = version,
    roles = listOf(AgentsRole(name = TELLER, allow = rules.toList())),
    units = emptyList(),
)

private suspend fun GuardBench.with(policy: AgentsPolicy) {
    issuer.policy = policy
    issuer.roles[USER] = listOf(AgentsRoleGrant(TELLER))
    eventually(10.seconds) { call(issuer.token(facts = scopes)) shouldBe DONE }
}

class PermissionsTest : FunSpec({
    context("an operation") {
        test("lets in who has a role that allows it, and nobody else, as soon as an administrator changes that") {
            GuardBench.open { bench ->
                bench.with(policyOf(1, AgentsRule(CLOSE)))
                val token = bench.issuer.token(facts = scopes)
                bench.call(token = token, permission = CLOSE) shouldBe DONE
                bench.issuer.policy = policyOf(2)
                bench.issuer.end(kind = "policy", subject = "2")
                eventually(5.seconds) { bench.call(token = token, permission = CLOSE) shouldBe FORBIDDEN }
                bench.issuer.policy = policyOf(LAST, AgentsRule(CLOSE))
                bench.issuer.end(kind = "policy", subject = "$LAST")
                eventually(5.seconds) { bench.call(token = token, permission = CLOSE) shouldBe DONE }
                bench.issuer.roles.clear()
                bench.issuer.end(kind = "rights", subject = "group:g-1")
                eventually(5.seconds) { bench.call(token = token, permission = CLOSE) shouldBe FORBIDDEN }
            }
        }

        test("refuses what the app may not do, and what the agent never declared") {
            GuardBench.open { bench ->
                bench.with(policyOf(1, AgentsRule("*")))
                bench.call(token = bench.issuer.token(), permission = CLOSE) shouldBe FORBIDDEN
                val everything = Issuer.user + ("scope" to JsonValue.Text("permissions"))
                bench.call(token = bench.issuer.token(facts = everything), permission = CLOSE) shouldBe DONE
                val token = bench.issuer.token(facts = everything)
                bench.call(token = token, permission = "orders.typo") shouldBe FORBIDDEN
            }
        }

        test("asks a user to sign in again where a role wants a stronger login, and lets them in after that") {
            GuardBench.open { bench ->
                val strong = AgentsCondition(kind = "assurance", least = Assurance.Multiple.name)
                val rule = AgentsRule(permission = CLOSE, conditions = listOf(strong))
                bench.with(policyOf(1, rule))
                val weak = bench.issuer.token(facts = scopes)
                bench.call(token = weak, permission = CLOSE) shouldBe REFUSED
                bench.challenge(token = weak, permission = CLOSE) shouldContain "insufficient_user_authentication"
                val stronger = scopes + ("acr" to JsonValue.Text(Assurance.Multiple.reference))
                bench.call(token = bench.issuer.token(facts = stronger), permission = CLOSE) shouldBe DONE
            }
        }

        test("that is critical is closed earlier than others while the auth service is away") {
            GuardBench.open(configure = { criticalOutageTime = 1.seconds }) { bench ->
                bench.with(policyOf(1, AgentsRule("*")))
                val token = bench.issuer.token(facts = scopes)
                bench.call(token = token, permission = CLOSE) shouldBe DONE
                bench.issuer.isBroken = true
                eventually(5.seconds) { bench.call(token = token, permission = CLOSE) shouldBe REFUSED }
                bench.call(token = token, permission = CANCEL) shouldBe DONE
            }
        }
    }

    context("rights nobody knows") {
        test("allow nothing until the auth service tells them") {
            GuardBench.open { bench ->
                eventually(10.seconds) { bench.call(bench.issuer.token()) shouldBe DONE }
                bench.issuer.isBroken = true
                val token = bench.issuer.token(facts = scopes)
                bench.call(token = token, permission = CANCEL) shouldBe REFUSED
                bench.issuer.isSecretive = true
                bench.issuer.isBroken = false
                bench.issuer.policy = policyOf(1, AgentsRule("*"))
                bench.issuer.roles[USER] = listOf(AgentsRoleGrant(TELLER))
                bench.call(token = token, permission = CANCEL) shouldBe REFUSED
                bench.issuer.isSecretive = false
                eventually(5.seconds) { bench.call(token = token, permission = CANCEL) shouldBe DONE }
            }
        }

        test("let everything pass while a tenant tries its policy out") {
            GuardBench.open { bench ->
                bench.issuer.policy = policyOf(1).copy(probingUntil = Clock.System.now() + 1.hours)
                val token = bench.issuer.token(facts = scopes)
                eventually(10.seconds) { bench.call(token = token, permission = CANCEL) shouldBe DONE }
            }
        }
    }

    context("the check in an agent") {
        test("compares the resource and the values, and says why") {
            val decisions = mutableListOf<Decision>()
            GuardBench.open(work = { guard ->
                decisions.clear()
                val order = Resource(type = ORDER, id = "o-1")
                val permissions = guard.permissions
                decisions += permissions.check(CANCEL, order) { attribute(AMOUNT, LIMIT) }
                decisions += permissions.check(CANCEL, order) { attribute(AMOUNT, "100.01".toBigDecimal()) }
                decisions += permissions.check(CANCEL, order)
                decisions += permissions.check(CANCEL)
                decisions += permissions.check(CANCEL, order) { attribute(name = AMOUNT, value = "$LIMIT") }
                decisions += permissions.check(CANCEL, order) { attribute("isGift", isSet = true) }
                decisions += permissions.check("orders.typo")
            }) { bench ->
                bench.with(policyOf(1, AgentsRule(CANCEL, listOf(small))))
                bench.call(token = bench.issuer.token(facts = scopes), permission = CANCEL) shouldBe DONE
                decisions.map(Decision::reason) shouldBe listOf(
                    DecisionReason.Granted,
                    DecisionReason.Unmet,
                    DecisionReason.Unmet,
                    DecisionReason.Undeclared,
                    DecisionReason.Undeclared,
                    DecisionReason.Undeclared,
                    DecisionReason.Undeclared,
                )
                decisions[1].steps.single().unmet shouldBe listOf("number")
                decisions[1].version shouldBe 1
                val outside = bench.guard.permissions.check(CLOSE)
                outside.reason shouldBe DecisionReason.Anonymous
            }
        }

        test("keeps what the caller may see of a list, and answers a chain of outcomes") {
            val kept = mutableListOf<String>()
            GuardBench.open(work = { guard ->
                kept.clear()
                kept += guard.permissions.filter(CANCEL, listOf("o-1", "o-2")) { id -> Resource(type = ORDER, id = id) }
                val own = guard.permissions.require(CANCEL, Resource(type = ORDER, id = "o-2"))
                own.shouldBeInstanceOf<Outcome.Success<*>>()
                val foreign = guard.permissions.require(CANCEL, Resource(type = ORDER, id = "o-1"))
                foreign.shouldBeInstanceOf<Outcome.Failure<*>>()
            }) { bench ->
                bench.issuer.policy = policyOf(1, AgentsRule(CANCEL))
                bench.issuer.roles[USER] = listOf(AgentsRoleGrant(role = TELLER, type = ORDER, resource = "o-2"))
                val token = bench.issuer.token(facts = scopes)
                eventually(10.seconds) { bench.call(token = token, permission = CANCEL) shouldBe DONE }
                kept shouldBe listOf("o-2")
            }
        }
    }

    context("the permissions of an agent") {
        test("are told to the auth service once") {
            GuardBench.open { bench ->
                eventually(10.seconds) {
                    bench.issuer.declared.map { found -> found.name } shouldBe listOf(CANCEL, CLOSE)
                }
                val cancel = bench.issuer.declared.first()
                cancel.resource shouldBe ORDER
            }
        }

        test("are not told again when they belong to another agent") {
            GuardBench.open(prepare = { issuer -> issuer.isForeign = true }) { bench ->
                eventually(10.seconds) { bench.call(bench.issuer.token()) shouldBe DONE }
                delay(500.milliseconds)
                bench.issuer.declared.size shouldBe 2
            }
        }
    }
})
