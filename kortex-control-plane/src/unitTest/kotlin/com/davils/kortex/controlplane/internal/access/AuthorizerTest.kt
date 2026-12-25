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

package com.davils.kortex.controlplane.internal.access

import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS_ID
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val READER: String = "reader"

class AuthorizerTest : FunSpec({
    context("the grants of the role bindings") {
        test("let a bound subject do what its role names, from the caches, and follow every change of them") {
            withCaches { parts ->
                val authorizer = parts.authorizer
                val orders = checkNotNull(authorizer.callerOf(ORDERS_ID))
                authorizer.refusalOf(orders, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe
                    ControlPlaneFailure.Denied
                parts.roles.put(roleOf(READER, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST))
                parts.roleBindings.put(bindingOf(name = READER, role = READER, subject = ORDERS_ID))
                awaitThat {
                    parts.bindingCache.snapshot.items
                        .isNotEmpty() &&
                        parts.roleCache.snapshot.items
                            .isNotEmpty()
                }
                authorizer.refusalOf(orders, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe null
                authorizer.refusalOf(orders, ControlPlaneKind.ROLES, ControlPlaneVerb.PUT) shouldBe
                    ControlPlaneFailure.Denied
                parts.roleBindings.put(bindingOf(name = "other", role = READER, subject = PAYMENTS_ID))
                awaitThat { parts.bindingCache.snapshot.items.size == 2 }
                val payments = checkNotNull(authorizer.callerOf(PAYMENTS_ID))
                authorizer.refusalOf(payments, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe null
                authorizer.refusalOf(payments, ControlPlaneKind.INSTANCES, ControlPlaneVerb.LIST) shouldBe
                    ControlPlaneFailure.Denied
            }
        }

        test("are unknown, not missing, while neither the caches nor etcd can tell them") {
            withParts { parts, broken ->
                parts.roles.put(roleOf(READER, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST))
                parts.roleBindings.put(bindingOf(name = READER, role = READER, subject = ORDERS_ID))
                val orders = checkNotNull(parts.authorizer.callerOf(ORDERS_ID))
                broken.isBroken = true
                val refusal = parts.authorizer.refusalOf(orders, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST)
                refusal shouldBe ControlPlaneFailure.Unavailable
            }
        }

        test("index every right of a role for every subject that holds it") {
            val role = roleOf(READER, ControlPlaneKind.ROLES, ControlPlaneVerb.GET)
            val grants = Grants.of(
                roles = listOf(role),
                bindings = listOf(
                    bindingOf(name = READER, role = READER, subject = ORDERS_ID),
                    bindingOf(name = "orphan", role = "missing", subject = PAYMENTS_ID),
                ),
                roleRevision = 1L,
                bindingRevision = 2L,
            )
            grants.allows(ORDERS_ID, ControlPlaneKind.ROLES, ControlPlaneVerb.GET) shouldBe true
            grants.allows(PAYMENTS_ID, ControlPlaneKind.ROLES, ControlPlaneVerb.GET) shouldBe false
            grants.roleRevision shouldBe 1L
            grants.bindingRevision shouldBe 2L
        }
    }
})
