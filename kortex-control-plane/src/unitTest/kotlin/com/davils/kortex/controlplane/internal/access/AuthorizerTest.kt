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

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.ORDERS_ID
import com.davils.kortex.controlplane.fixture.PAYMENTS_ID
import com.davils.kortex.controlplane.fixture.TRUST_DOMAIN
import com.davils.kortex.controlplane.fixture.awaitThat
import com.davils.kortex.controlplane.fixture.bindingOf
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.fixture.withCaches
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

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

        test("are read from the cache that synced and from etcd for the one that did not") {
            withParts { parts, _ ->
                parts.roles.put(roleOf(READER, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST))
                parts.roleBindings.put(bindingOf(name = READER, role = READER, subject = ORDERS_ID))
                val authorizer = parts.authorizer
                val orders = checkNotNull(authorizer.callerOf(ORDERS_ID))
                val access = checkNotNull(
                    authorizer.accessOf(orders, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST).getOrNull(),
                )
                coroutineScope {
                    val running = launch { parts.roleCache.run() }
                    awaitThat { parts.roleCache.isSynced }
                    authorizer.refusalOf(orders, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe null
                    parts.roleBindings.delete(name = READER, version = null)
                    authorizer.refusalOf(orders, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe
                        ControlPlaneFailure.Denied
                    authorizer.isStanding(access, ControlPlaneKind.ROLES, ControlPlaneVerb.LIST) shouldBe true
                    running.cancelAndJoin()
                }
            }
        }

        test("leave a caller that is no service, and one without a name, without the configs of a service") {
            withParts { parts, _ ->
                val node = checkNotNull(parts.authorizer.callerOf("spiffe://$TRUST_DOMAIN/node/first"))
                listOf(node, null).forEach { caller ->
                    parts.authorizer.accessOf(caller, ControlPlaneKind.CONFIGS, ControlPlaneVerb.LIST) shouldBe
                        Outcome.Failure(ControlPlaneFailure.Denied)
                }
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
