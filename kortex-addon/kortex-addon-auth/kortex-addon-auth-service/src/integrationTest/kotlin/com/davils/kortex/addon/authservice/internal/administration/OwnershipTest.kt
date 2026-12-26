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

import com.davils.kortex.addon.authguard.Assurance
import com.davils.kortex.addon.authservice.fixture.RoleBench
import com.davils.kortex.addon.authservice.fixture.given
import com.davils.kortex.addon.authservice.fixture.problem
import com.davils.kortex.addon.authservice.internal.permission.PermissionProblem
import com.davils.kortex.addon.authservice.internal.permission.PlatformRoles
import com.davils.kortex.addon.authservice.internal.ticket.Ticket
import com.davils.kortex.addon.authservice.internal.ticket.TicketPurpose
import com.davils.kortex.addon.authservice.internal.ticket.Tickets
import com.davils.krypt.core.SecretText
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days

private const val MIRIAM: String = "miriam"

class OwnershipTest : FunSpec({
    context("the code of the first owner") {
        test("works once, for a user with two factors, and only while nobody owned the tenant") {
            RoleBench.open(isOwned = false) { roles ->
                val tools = roles.bench.tools
                val code = tools.tokens.next()
                val ownership = Ownership(desk = roles.desk, tools = tools, code = code)
                val miriam = roles.person(MIRIAM)
                val weak = roles.person("weak", Assurance.Single)
                ownership.claim(weak, code).problem() shouldBe PermissionProblem.Weak
                ownership.claim(miriam, SecretText.of("x")).problem() shouldBe PermissionProblem.NotAllowed
                ownership.claim(miriam, tools.tokens.next()).problem() shouldBe PermissionProblem.NotAllowed
                ownership.claim(miriam, code).given()
                roles.rolesOf(miriam) shouldContainExactly listOf(PlatformRoles.OWNER)
                ownership.claim(roles.person("second"), code).problem() shouldBe PermissionProblem.NotAllowed
            }
        }

        test("is worth nothing in a tenant with an owner") {
            RoleBench.open { roles ->
                val tools = roles.bench.tools
                val code = tools.tokens.next()
                val ownership = Ownership(desk = roles.desk, tools = tools, code = code)
                ownership.claim(roles.person(MIRIAM), code).problem() shouldBe PermissionProblem.NotAllowed
            }
        }
    }

    context("a code the service issued") {
        test("works once and not after seven days") {
            RoleBench.open { roles ->
                val tools = roles.bench.tools
                val ownership = Ownership(desk = roles.desk, tools = tools, code = null)
                val codes = List(2) { tools.tokens.next() }
                codes.forEach { code ->
                    val digest = checkNotNull(tools.tokens.digestOrNull(code))
                    val ticket = Ticket(purpose = TicketPurpose.Owner, account = null, subject = null)
                    val at = roles.bench.clock.now()
                    roles.bench.within {
                        val tickets = Tickets(this, roles.bench.tenantId)
                        tickets.issue(ticket = ticket, digest = digest, at = at, expiresAt = at + 7.days)
                    }
                }
                val miriam = roles.person(MIRIAM)
                ownership.claim(miriam, codes.first()).given()
                ownership.claim(miriam, codes.first()).problem() shouldBe PermissionProblem.NotAllowed
                roles.bench.clock.advance(8.days)
                ownership.claim(miriam, codes.last()).problem() shouldBe PermissionProblem.NotAllowed
            }
        }
    }
})
